package com.jobv9n

import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.slf4j.event.*


fun Application.configurePlugins() {
    val isDevelopment = environment.config.propertyOrNull("ktor.development")?.getString()?.toBoolean() ?: false

    // CORS
    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Patch)

        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)

        anyHost() // For development - restrict in production
        allowCredentials = true
    }

    // JSON Serialization
    install(ContentNegotiation) {
        json()
    }

    install(CallLogging) {
        level = Level.INFO
        filter { call -> call.request.path().startsWith("/") }
    }

    install(StatusPages) {
        exception<Throwable> { call, cause ->
            val path = call.request.path()

            if (path.startsWith("/cities") || path.startsWith("/api") || path.startsWith("/health")) {
                if (isDevelopment) {
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        mapOf(
                            "error" to "Internal Server Error",
                            "message" to (cause.message ?: "Unknown error"),
                            "stackTrace" to cause.stackTraceToString()
                        )
                    )
                } else {
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        mapOf("error" to "Internal Server Error")
                    )
                }
            } else {
                // Return text for web pages
                if (isDevelopment) {
                    call.respondText(
                        text = "500: ${cause.message}\n\nStack trace:\n${cause.stackTraceToString()}",
                        status = HttpStatusCode.InternalServerError
                    )
                } else {
                    call.respondText(
                        text = "500: Internal Server Error",
                        status = HttpStatusCode.InternalServerError
                    )
                }
            }
        }
    }

    // Basic Routes
    routing {
        get("/api") {
            call.respond(mapOf("message" to "Event Sourcing API is running"))
        }

        get("/health") {
            call.respond(mapOf(
                "status" to "UP",
                "mode" to if (isDevelopment) "DEVELOPMENT" else "PRODUCTION",
                "version" to "1.0.0"
            ))
        }
    }

}
