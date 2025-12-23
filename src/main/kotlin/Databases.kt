package com.jobv9n

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import com.jobv9n.eventsourcing.SqlEventStore
import com.jobv9n.commands.*
import com.jobv9n.query.CityReadModelRepository
import com.jobv9n.domain.City

fun Application.configureDatabases() {
    val dataSource = configureDatabasePool()
    val dbConnection = dataSource.getPooledConnection()

    val eventStore = SqlEventStore(dbConnection)
    val commandHandler = CityCommandHandler(eventStore)
    val readModelRepository = CityReadModelRepository(dbConnection)

    kotlinx.coroutines.runBlocking {
        val allEvents = eventStore.loadAllEvents()
        readModelRepository.rebuildFromEvents(allEvents)
    }

    configureWebRoutes(dbConnection, eventStore, commandHandler, readModelRepository)
    configureAdvancedEventSourcing(eventStore, readModelRepository)

    routing {
    
        // Create city
        post("/cities") {
            val request = call.receive<CreateCityRequest>()
            val command = CreateCityCommand(
                name = request.name,
                population = request.population
            )
            val cityId = commandHandler.handle(command)

            // Update read
            val events = eventStore.loadEvents(cityId)
            events.forEach { event -> readModelRepository.applyEvent(event) }

            call.respond(HttpStatusCode.Created, mapOf("id" to cityId))
        }
    
        // Read city
        get("/cities/{id}") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val cityReadModel = readModelRepository.findById(id)

            if (cityReadModel != null) {
                call.respond(HttpStatusCode.OK, City(
                    id = id,
                    name = cityReadModel.name,
                    population = cityReadModel.population
                ))
            } else {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to "City not found"))
            }
        }

        // List all cities
        get("/cities") {
            val cities = readModelRepository.findAll()
            call.respond(HttpStatusCode.OK, cities.map {
                City(id = it.id, name = it.name, population = it.population)
            })
        }

        // Update city
        put("/cities/{id}") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val request = call.receive<UpdateCityRequest>()

            val command = UpdateCityCommand(
                cityId = id,
                name = request.name,
                population = request.population
            )

            try {
                commandHandler.handle(command)

                // Update read model
                val events = eventStore.loadEvents(id)
                events.forEach { event -> readModelRepository.applyEvent(event) }

                call.respond(HttpStatusCode.OK, mapOf("message" to "City updated"))
            } catch (e: IllegalArgumentException) {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to e.message))
            }
        }
    
        // Delete city
        delete("/cities/{id}") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")

            val command = DeleteCityCommand(cityId = id)

            try {
                commandHandler.handle(command)

                // Update read model
                val events = eventStore.loadEvents(id)
                events.forEach { event -> readModelRepository.applyEvent(event) }

                call.respond(HttpStatusCode.OK, mapOf("message" to "City deleted"))
            } catch (e: IllegalArgumentException) {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to e.message))
            }
        }

        // Get event history for a city
        get("/cities/{id}/events") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val events = eventStore.loadEvents(id)

            call.respond(HttpStatusCode.OK, events.map { event ->
                mapOf(
                    "eventId" to event.eventId,
                    "eventType" to event.eventType,
                    "aggregateId" to event.aggregateId,
                    "version" to event.version,
                    "timestamp" to event.timestamp
                )
            })
        }
    }
}

@kotlinx.serialization.Serializable
data class CreateCityRequest(val name: String, val population: Int)

@kotlinx.serialization.Serializable
data class UpdateCityRequest(val name: String, val population: Int)

