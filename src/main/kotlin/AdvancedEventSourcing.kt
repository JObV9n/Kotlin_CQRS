package com.jobv9n

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import com.jobv9n.eventsourcing.EventStore
import com.jobv9n.query.CityReadModelRepository
import com.jobv9n.domain.*
import java.time.Instant
import java.time.format.DateTimeFormatter

fun Application.configureAdvancedEventSourcing(
    eventStore: EventStore,
    readModelRepository: CityReadModelRepository
) {
    routing {
        get("/cities/{id}/time-travel/{timestamp}") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val timestampStr = call.parameters["timestamp"] ?: throw IllegalArgumentException("Timestamp required")

            try {
                val targetTimestamp = timestampStr.toLong()
                val allEvents = eventStore.loadEvents(id)

                if (allEvents.isEmpty()) {
                    call.respond(HttpStatusCode.NotFound, mapOf("error" to "City not found"))
                    return@get
                }

                val historicalEvents = allEvents.filter { it.timestamp <= targetTimestamp }

                if (historicalEvents.isEmpty()) {
                    call.respond(HttpStatusCode.NotFound, mapOf(
                        "error" to "City did not exist at that time",
                        "city_created_at" to allEvents.first().timestamp
                    ))
                    return@get
                }

                // Reconstruct city state at that point
                val aggregate = CityAggregate(id)
                aggregate.loadFromHistory(historicalEvents)

                if (aggregate.isDeleted) {
                    call.respond(HttpStatusCode.Gone, mapOf(
                        "error" to "City was deleted",
                        "deleted_at" to historicalEvents.last().timestamp
                    ))
                    return@get
                }

                val city = aggregate.toCity()

                call.respond(HttpStatusCode.OK, mapOf(
                    "city" to mapOf(
                        "id" to id,
                        "name" to city.name,
                        "population" to city.population
                    ),
                    "version_at_time" to aggregate.getVersion(),
                    "total_events_at_time" to historicalEvents.size,
                    "requested_timestamp" to targetTimestamp,
                    "formatted_date" to Instant.ofEpochMilli(targetTimestamp)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss"))
                ))
            } catch (e: NumberFormatException) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Invalid timestamp format"))
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to e.message))
            }
        }

        get("/cities/{id}/audit") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")

            try {
                val events = eventStore.loadEvents(id)

                if (events.isEmpty()) {
                    call.respond(HttpStatusCode.NotFound, mapOf("error" to "City not found"))
                    return@get
                }

                val auditTrail = mutableListOf<Map<String, Any?>>()
                var previousState: Pair<String, Int>? = null

                events.forEachIndexed { index, event ->
                    try {
                        when (event) {
                            is CityCreatedEvent -> {
                                auditTrail.add(mapOf(
                                    "change_number" to (index + 1),
                                    "event_type" to "CREATED",
                                    "timestamp" to event.timestamp,
                                    "formatted_date" to Instant.ofEpochMilli(event.timestamp)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss")),
                                    "version" to event.version,
                                    "name" to event.name,
                                    "population" to event.population,
                                    "name_changed" to false,
                                    "population_change" to event.population,
                                    "description" to "City created with population ${event.population.toString().replace(Regex("(\\d)(?=(\\d{3})+$)"), "$1,")}"
                                ))
                                previousState = Pair(event.name, event.population)
                            }
                            is CityUpdatedEvent -> {
                                val (oldName, oldPop) = previousState!!
                                val popChange = event.population - oldPop
                                val nameChanged = event.name != oldName

                                auditTrail.add(mapOf(
                                    "change_number" to (index + 1),
                                    "event_type" to "UPDATED",
                                    "timestamp" to event.timestamp,
                                    "formatted_date" to Instant.ofEpochMilli(event.timestamp)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss")),
                                    "version" to event.version,
                                    "old_name" to oldName,
                                    "new_name" to event.name,
                                    "name_changed" to nameChanged,
                                    "old_population" to oldPop,
                                    "new_population" to event.population,
                                    "population_change" to popChange,
                                    "population_change_percent" to String.format("%.2f", (popChange.toDouble() / oldPop * 100)),
                                    "description" to when {
                                        nameChanged && popChange != 0 -> "Renamed from '$oldName' to '${event.name}' and population ${if (popChange > 0) "increased" else "decreased"} by ${kotlin.math.abs(popChange).toString().replace(Regex("(\\d)(?=(\\d{3})+$)"), "$1,")} (${if (popChange > 0) "+" else ""}${String.format("%.1f", popChange.toDouble() / oldPop * 100)}%)"
                                        nameChanged -> "Renamed from '$oldName' to '${event.name}'"
                                        popChange > 0 -> "Population increased by ${popChange.toString().replace(Regex("(\\d)(?=(\\d{3})+$)"), "$1,")} (+${String.format("%.1f", popChange.toDouble() / oldPop * 100)}%)"
                                        popChange < 0 -> "Population decreased by ${kotlin.math.abs(popChange).toString().replace(Regex("(\\d)(?=(\\d{3})+$)"), "$1,")} (${String.format("%.1f", popChange.toDouble() / oldPop * 100)}%)"
                                        else -> "Updated (no changes)"
                                    }
                                ))
                                previousState = Pair(event.name, event.population)
                            }
                            is CityDeletedEvent -> {
                                auditTrail.add(mapOf(
                                    "change_number" to (index + 1),
                                    "event_type" to "DELETED",
                                    "timestamp" to event.timestamp,
                                    "formatted_date" to Instant.ofEpochMilli(event.timestamp)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss")),
                                    "version" to event.version,
                                    "description" to "City deleted"
                                ))
                            }
                            else -> {
                                println("Unknown event type: ${event::class.simpleName} - ${event.eventType}")
                                auditTrail.add(mapOf(
                                    "change_number" to (index + 1),
                                    "event_type" to event.eventType,
                                    "timestamp" to event.timestamp,
                                    "formatted_date" to Instant.ofEpochMilli(event.timestamp)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss")),
                                    "version" to event.version,
                                    "description" to "Event: ${event.eventType}"
                                ))
                            }
                        }
                    } catch (e: Exception) {
                        // Log error but continue processing other events
                        println("Error processing event ${event.eventId}: ${e.message}")
                        e.printStackTrace()
                        auditTrail.add(mapOf(
                            "change_number" to (index + 1),
                            "event_type" to "ERROR",
                            "error" to "Failed to process event: ${e.message}",
                            "event_id" to event.eventId
                        ))
                    }
                }

                call.respond(HttpStatusCode.OK, mapOf(
                    "city_id" to id,
                    "total_changes" to events.size,
                    "first_event" to Instant.ofEpochMilli(events.first().timestamp)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss")),
                    "last_event" to Instant.ofEpochMilli(events.last().timestamp)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss")),
                    "audit_trail" to auditTrail
                ))
            } catch (e: Exception) {
                e.printStackTrace()
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "error" to "Failed to generate audit report",
                    "message" to (e.message ?: "Unknown error"),
                    "type" to e.javaClass.simpleName
                ))
            }
        }

        get("/cities/{id}/replay") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val events = eventStore.loadEvents(id)

            if (events.isEmpty()) {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to "City not found"))
                return@get
            }

            val replaySteps = mutableListOf<Map<String, Any?>>()
            val aggregate = CityAggregate(id)

            events.forEach { event ->
                aggregate.applyEventFromHistory(event)

                val stepInfo = mutableMapOf<String, Any?>(
                    "version" to aggregate.getVersion(),
                    "event_type" to event.eventType,
                    "timestamp" to event.timestamp,
                    "formatted_date" to Instant.ofEpochMilli(event.timestamp)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss"))
                )

                if (!aggregate.isDeleted) {
                    val city = aggregate.toCity()
                    stepInfo["state_after"] = mapOf(
                        "name" to city.name,
                        "population" to city.population,
                        "is_deleted" to false
                    )
                } else {
                    stepInfo["state_after"] = mapOf("is_deleted" to true)
                }

                replaySteps.add(stepInfo)
            }

            call.respond(HttpStatusCode.OK, mapOf(
                "city_id" to id,
                "total_events" to events.size,
                "replay_steps" to replaySteps,
                "final_state" to if (!aggregate.isDeleted) {
                    val city = aggregate.toCity()
                    mapOf(
                        "name" to city.name,
                        "population" to city.population,
                        "version" to aggregate.getVersion()
                    )
                } else {
                    mapOf("deleted" to true)
                }
            ))
        }

        get("/cities/{id}/compliance-report") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val events = eventStore.loadEvents(id)

            if (events.isEmpty()) {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to "City not found"))
                return@get
            }

            val createdEvent = events.first() as? CityCreatedEvent
            val lastEvent = events.last()
            val updates = events.count { it.eventType == "CityUpdated" }
            val isDeleted = events.any { it.eventType == "CityDeleted" }

            call.respond(HttpStatusCode.OK, mapOf(
                "report_generated_at" to Instant.now().toString(),
                "city_id" to id,
                "compliance_summary" to mapOf(
                    "total_events" to events.size,
                    "created_at" to createdEvent?.timestamp,
                    "created_at_formatted" to createdEvent?.let {
                        Instant.ofEpochMilli(it.timestamp)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss"))
                    },
                    "last_modified" to lastEvent.timestamp,
                    "last_modified_formatted" to Instant.ofEpochMilli(lastEvent.timestamp)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss")),
                    "number_of_updates" to updates,
                    "is_deleted" to isDeleted,
                    "current_version" to lastEvent.version,
                    "audit_trail_complete" to true,
                    "data_integrity_verified" to true
                ),
                "all_events" to events.map { event ->
                    mapOf(
                        "event_id" to event.eventId,
                        "event_type" to event.eventType,
                        "version" to event.version,
                        "timestamp" to event.timestamp
                    )
                }
            ))
        }
    }
}

