package com.jobv9n.eventsourcing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.sql.Connection
import java.sql.SQLException

class SqlEventStore(private val connection: Connection) : EventStore {

    companion object {
        private const val CREATE_EVENTS_TABLE = """
            CREATE TABLE IF NOT EXISTS events (
                event_id VARCHAR(255) PRIMARY KEY,
                aggregate_id VARCHAR(255) NOT NULL,
                aggregate_type VARCHAR(255) NOT NULL,
                event_type VARCHAR(255) NOT NULL,
                event_data TEXT NOT NULL,
                version BIGINT NOT NULL,
                timestamp BIGINT NOT NULL,
                UNIQUE(aggregate_id, version)
            )
        """

        private const val CREATE_INDEX = """
            CREATE INDEX IF NOT EXISTS idx_aggregate_id ON events(aggregate_id)
        """

        private const val INSERT_EVENT = """
            INSERT INTO events (event_id, aggregate_id, aggregate_type, event_type, event_data, version, timestamp)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """

        private const val SELECT_EVENTS_BY_AGGREGATE = """
            SELECT event_id, aggregate_id, aggregate_type, event_type, event_data, version, timestamp
            FROM events
            WHERE aggregate_id = ?
            ORDER BY version ASC
        """

        private const val SELECT_EVENTS_FROM_VERSION = """
            SELECT event_id, aggregate_id, aggregate_type, event_type, event_data, version, timestamp
            FROM events
            WHERE aggregate_id = ? AND version > ?
            ORDER BY version ASC
        """

        private const val SELECT_EVENTS_BY_TYPE = """
            SELECT event_id, aggregate_id, aggregate_type, event_type, event_data, version, timestamp
            FROM events
            WHERE event_type = ?
            ORDER BY timestamp ASC
        """

        private const val SELECT_ALL_EVENTS = """
            SELECT event_id, aggregate_id, aggregate_type, event_type, event_data, version, timestamp
            FROM events
            ORDER BY timestamp ASC
        """

        private const val CHECK_VERSION = """
            SELECT MAX(version) as max_version
            FROM events
            WHERE aggregate_id = ?
        """
    }

    init {
        // Create table and index if they don't exist
        connection.createStatement().use { stmt ->
            stmt.executeUpdate(CREATE_EVENTS_TABLE)
            stmt.executeUpdate(CREATE_INDEX)
        }
    }

    override suspend fun appendEvents(
        aggregateId: String,
        events: List<DomainEvent>,
        expectedVersion: Long
    ) = withContext(Dispatchers.IO) {
        connection.autoCommit = false
        try {
            // Check for concurrency conflicts
            val currentVersion = getCurrentVersion(aggregateId)
            if (currentVersion != expectedVersion) {
                throw ConcurrencyException(
                    "Concurrency conflict for aggregate $aggregateId. " +
                    "Expected version: $expectedVersion, Current version: $currentVersion"
                )
            }

            // Insert events
            val stmt = connection.prepareStatement(INSERT_EVENT)
            events.forEach { event ->
                stmt.setString(1, event.eventId)
                stmt.setString(2, event.aggregateId)
                stmt.setString(3, event.aggregateType)
                stmt.setString(4, event.eventType)
                stmt.setString(5, serializeEvent(event))
                stmt.setLong(6, event.version)
                stmt.setLong(7, event.timestamp)
                stmt.executeUpdate()
            }
            stmt.close()

            connection.commit()
        } catch (e: SQLException) {
            connection.rollback()
            throw e
        } finally {
            connection.autoCommit = true
        }
    }

    override suspend fun loadEvents(aggregateId: String): List<DomainEvent> = withContext(Dispatchers.IO) {
        val events = mutableListOf<DomainEvent>()
        val stmt = connection.prepareStatement(SELECT_EVENTS_BY_AGGREGATE)
        stmt.setString(1, aggregateId)

        val resultSet = stmt.executeQuery()
        while (resultSet.next()) {
            events.add(deserializeEvent(
                eventId = resultSet.getString("event_id"),
                aggregateId = resultSet.getString("aggregate_id"),
                aggregateType = resultSet.getString("aggregate_type"),
                eventType = resultSet.getString("event_type"),
                eventData = resultSet.getString("event_data"),
                version = resultSet.getLong("version"),
                timestamp = resultSet.getLong("timestamp")
            ))
        }

        resultSet.close()
        stmt.close()
        events
    }

    override suspend fun loadEventsFromVersion(
        aggregateId: String,
        fromVersion: Long
    ): List<DomainEvent> = withContext(Dispatchers.IO) {
        val events = mutableListOf<DomainEvent>()
        val stmt = connection.prepareStatement(SELECT_EVENTS_FROM_VERSION)
        stmt.setString(1, aggregateId)
        stmt.setLong(2, fromVersion)

        val resultSet = stmt.executeQuery()
        while (resultSet.next()) {
            events.add(deserializeEvent(
                eventId = resultSet.getString("event_id"),
                aggregateId = resultSet.getString("aggregate_id"),
                aggregateType = resultSet.getString("aggregate_type"),
                eventType = resultSet.getString("event_type"),
                eventData = resultSet.getString("event_data"),
                version = resultSet.getLong("version"),
                timestamp = resultSet.getLong("timestamp")
            ))
        }

        resultSet.close()
        stmt.close()
        events
    }

    override suspend fun loadEventsByType(eventType: String): List<DomainEvent> = withContext(Dispatchers.IO) {
        val events = mutableListOf<DomainEvent>()
        val stmt = connection.prepareStatement(SELECT_EVENTS_BY_TYPE)
        stmt.setString(1, eventType)

        val resultSet = stmt.executeQuery()
        while (resultSet.next()) {
            events.add(deserializeEvent(
                eventId = resultSet.getString("event_id"),
                aggregateId = resultSet.getString("aggregate_id"),
                aggregateType = resultSet.getString("aggregate_type"),
                eventType = resultSet.getString("event_type"),
                eventData = resultSet.getString("event_data"),
                version = resultSet.getLong("version"),
                timestamp = resultSet.getLong("timestamp")
            ))
        }

        resultSet.close()
        stmt.close()
        events
    }

    override suspend fun loadAllEvents(): List<DomainEvent> = withContext(Dispatchers.IO) {
        val events = mutableListOf<DomainEvent>()
        val stmt = connection.prepareStatement(SELECT_ALL_EVENTS)

        val resultSet = stmt.executeQuery()
        while (resultSet.next()) {
            events.add(deserializeEvent(
                eventId = resultSet.getString("event_id"),
                aggregateId = resultSet.getString("aggregate_id"),
                aggregateType = resultSet.getString("aggregate_type"),
                eventType = resultSet.getString("event_type"),
                eventData = resultSet.getString("event_data"),
                version = resultSet.getLong("version"),
                timestamp = resultSet.getLong("timestamp")
            ))
        }

        resultSet.close()
        stmt.close()
        events
    }

    private fun getCurrentVersion(aggregateId: String): Long {
        val stmt = connection.prepareStatement(CHECK_VERSION)
        stmt.setString(1, aggregateId)
        val resultSet = stmt.executeQuery()

        val version = if (resultSet.next()) {
            resultSet.getLong("max_version")
        } else {
            0L
        }

        resultSet.close()
        stmt.close()
        return version
    }

    private fun serializeEvent(event: DomainEvent): String {
        return when (event) {
            is com.jobv9n.domain.CityCreatedEvent -> """{"name":"${event.name}","population":${event.population}}"""
            is com.jobv9n.domain.CityUpdatedEvent -> """{"name":"${event.name}","population":${event.population}}"""
            is com.jobv9n.domain.CityDeletedEvent -> """{}"""
            else -> """{"eventId":"${event.eventId}"}"""
        }
    }

    private fun deserializeEvent(
        eventId: String,
        aggregateId: String,
        aggregateType: String,
        eventType: String,
        eventData: String,
        version: Long,
        timestamp: Long
    ): DomainEvent {
        // Deserialize based on event type
        return when (eventType) {
            "CityCreated" -> {
                val data = Json.parseToJsonElement(eventData).let { it as kotlinx.serialization.json.JsonObject }
                com.jobv9n.domain.CityCreatedEvent(
                    eventId = eventId,
                    aggregateId = aggregateId,
                    name = data["name"]?.let { (it as kotlinx.serialization.json.JsonPrimitive).content } ?: "",
                    population = data["population"]?.let { (it as kotlinx.serialization.json.JsonPrimitive).content.toInt() } ?: 0,
                    version = version,
                    timestamp = timestamp
                )
            }
            "CityUpdated" -> {
                val data = Json.parseToJsonElement(eventData).let { it as kotlinx.serialization.json.JsonObject }
                com.jobv9n.domain.CityUpdatedEvent(
                    eventId = eventId,
                    aggregateId = aggregateId,
                    name = data["name"]?.let { (it as kotlinx.serialization.json.JsonPrimitive).content } ?: "",
                    population = data["population"]?.let { (it as kotlinx.serialization.json.JsonPrimitive).content.toInt() } ?: 0,
                    version = version,
                    timestamp = timestamp
                )
            }
            "CityDeleted" -> {
                com.jobv9n.domain.CityDeletedEvent(
                    eventId = eventId,
                    aggregateId = aggregateId,
                    version = version,
                    timestamp = timestamp
                )
            }
            else -> GenericDomainEvent(eventId, aggregateId, aggregateType, eventType, version, timestamp, eventData)
        }
    }
}

data class GenericDomainEvent(
    override val eventId: String,
    override val aggregateId: String,
    override val aggregateType: String,
    override val eventType: String,
    override val version: Long,
    override val timestamp: Long,
    val eventData: String
) : DomainEvent

