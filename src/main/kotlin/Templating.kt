package com.jobv9n

import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.thymeleaf.*
import io.ktor.server.request.*
import io.ktor.http.*
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver

fun Application.configureTemplating() {
    install(Thymeleaf) {
        setTemplateResolver(ClassLoaderTemplateResolver().apply {
            prefix = "templates/"
            suffix = ".html"
            characterEncoding = "utf-8"
        })
    }
}

fun Application.configureWebRoutes(
    dbConnection: java.sql.Connection,
    eventStore: com.jobv9n.eventsourcing.EventStore,
    commandHandler: com.jobv9n.commands.CityCommandHandler,
    readModelRepository: com.jobv9n.query.CityReadModelRepository
) {
    routing {
        // Home page - list all cities
        get("/") {
            val cities = readModelRepository.findAll()
            call.respond(ThymeleafContent("index", mapOf(
                "cities" to cities,
                "pageTitle" to "City Management - Event Sourcing Demo"
            )))
        }

        // Demo page
        get("/demo") {
            call.respond(ThymeleafContent("demo", mapOf(
                "pageTitle" to "Event Sourcing Power Demo"
            )))
        }

        // City details page
        get("/cities/{id}") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val cityReadModel = readModelRepository.findById(id)

            if (cityReadModel != null) {
                val events = eventStore.loadEvents(id)
                call.respond(ThymeleafContent("city-details", mapOf(
                    "city" to cityReadModel,
                    "events" to events.map { event ->
                        mapOf(
                            "eventId" to event.eventId,
                            "eventType" to event.eventType,
                            "version" to event.version,
                            "timestamp" to event.timestamp,
                            "formattedDate" to java.time.Instant.ofEpochMilli(event.timestamp)
                                .atZone(java.time.ZoneId.systemDefault())
                                .format(java.time.format.DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm:ss"))
                        )
                    },
                    "pageTitle" to "City: ${cityReadModel.name}"
                )))
            } else {
                call.respondRedirect("/")
            }
        }

        // Create city form
        get("/cities/new") {
            call.respond(ThymeleafContent("create-city", mapOf(
                "pageTitle" to "Add New City"
            )))
        }

        // Handle create city
        post("/cities/create") {
            val params = call.receiveParameters()
            val name = params["name"] ?: throw IllegalArgumentException("Name required")
            val population = params["population"]?.toIntOrNull() ?: throw IllegalArgumentException("Population required")

            val command = com.jobv9n.commands.CreateCityCommand(
                name = name,
                population = population
            )
            val cityId = commandHandler.handle(command)

            // Update read model
            val events = eventStore.loadEvents(cityId)
            events.forEach { event -> readModelRepository.applyEvent(event) }

            call.respondRedirect("/cities/$cityId")
        }

        // Edit city form
        get("/cities/{id}/edit") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val cityReadModel = readModelRepository.findById(id)

            if (cityReadModel != null) {
                call.respond(ThymeleafContent("edit-city", mapOf(
                    "city" to cityReadModel,
                    "pageTitle" to "Edit City: ${cityReadModel.name}"
                )))
            } else {
                call.respondRedirect("/")
            }
        }

        // Handle update city
        post("/cities/{id}/update") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")
            val params = call.receiveParameters()
            val name = params["name"] ?: throw IllegalArgumentException("Name required")
            val population = params["population"]?.toIntOrNull() ?: throw IllegalArgumentException("Population required")

            val command = com.jobv9n.commands.UpdateCityCommand(
                cityId = id,
                name = name,
                population = population
            )

            try {
                commandHandler.handle(command)
                val events = eventStore.loadEvents(id)
                events.forEach { event -> readModelRepository.applyEvent(event) }
                call.respondRedirect("/cities/$id")
            } catch (e: IllegalArgumentException) {
                call.respondRedirect("/")
            }
        }

        // Handle delete city
        post("/cities/{id}/delete") {
            val id = call.parameters["id"] ?: throw IllegalArgumentException("Invalid ID")

            val command = com.jobv9n.commands.DeleteCityCommand(cityId = id)

            try {
                commandHandler.handle(command)
                val events = eventStore.loadEvents(id)
                events.forEach { event -> readModelRepository.applyEvent(event) }
                call.respondRedirect("/")
            } catch (e: IllegalArgumentException) {
                call.respondRedirect("/")
            }
        }
    }
}

