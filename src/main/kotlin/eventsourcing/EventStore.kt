package com.jobv9n.eventsourcing

interface EventStore {

    suspend fun appendEvents(aggregateId: String, events: List<DomainEvent>, expectedVersion: Long)
    suspend fun loadEvents(aggregateId: String): List<DomainEvent>

    suspend fun loadEventsFromVersion(aggregateId: String, fromVersion: Long): List<DomainEvent>
    suspend fun loadEventsByType(eventType: String): List<DomainEvent>
    suspend fun loadAllEvents(): List<DomainEvent>
}

class ConcurrencyException(message: String) : Exception(message)

