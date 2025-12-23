package com.jobv9n

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.application.*
import java.sql.Connection

fun Application.configureDatabasePool(): HikariDataSource {
    val isDevelopment = environment.config.propertyOrNull("ktor.development")?.getString()?.toBoolean() ?: false

    val config = HikariConfig().apply {
        if (isDevelopment) {
            jdbcUrl = "jdbc:h2:mem:eventstore;DB_CLOSE_DELAY=-1;MODE=PostgreSQL"
            driverClassName = "org.h2.Driver"
            username = "sa"
            password = ""
        } else {
            jdbcUrl = environment.config.propertyOrNull("database.url")?.getString()
                ?: "jdbc:postgresql://localhost:5432/eventstore"
            driverClassName = "org.postgresql.Driver"
            username = environment.config.propertyOrNull("database.user")?.getString() ?: "postgres"
            password = environment.config.propertyOrNull("database.password")?.getString() ?: ""
        }
//pool cofig
        maximumPoolSize = 10
        minimumIdle = 2
        idleTimeout = 600000
        connectionTimeout = 30000
        maxLifetime = 1800000

        // Validation check
        connectionTestQuery = "SELECT 1"
        validationTimeout = 5000
    }

    val dataSource = HikariDataSource(config)

    return dataSource
}

fun HikariDataSource.getPooledConnection(): Connection = this.connection

