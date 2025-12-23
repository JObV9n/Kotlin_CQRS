package com.jobv9n.eventsourcing

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

interface DomainEvent {
    val eventId: String
    val aggregateId: String
    val aggregateType: String
    val eventType: String
    val timestamp: Long
    val version: Long
}

@Serializable
data class EventMetadata(
    val eventId: String = UUID.randomUUID().toString(),
    val aggregateId: String,
    val aggregateType: String,
    val eventType: String,
    val timestamp: Long = Instant.now().toEpochMilli(),
    val version: Long
)

