package com.jobv9n.domain

import com.jobv9n.eventsourcing.DomainEvent
import kotlinx.serialization.Serializable
import java.util.UUID

sealed class CityEvent : DomainEvent {
    abstract override val eventId: String
    abstract override val aggregateId: String
    abstract override val version: Long
    abstract override val timestamp: Long

    override val aggregateType: String get() = "City"
}

@Serializable
data class CityCreatedEvent(
    override val eventId: String = UUID.randomUUID().toString(),
    override val aggregateId: String,
    val name: String,
    val population: Int,
    override val version: Long,
    override val timestamp: Long = System.currentTimeMillis()
) : CityEvent() {
    override val eventType: String get() = "CityCreated"
}

@Serializable
data class CityUpdatedEvent(
    override val eventId: String = UUID.randomUUID().toString(),
    override val aggregateId: String,
    val name: String,
    val population: Int,
    override val version: Long,
    override val timestamp: Long = System.currentTimeMillis()
) : CityEvent() {
    override val eventType: String get() = "CityUpdated"
}

@Serializable
data class CityDeletedEvent(
    override val eventId: String = UUID.randomUUID().toString(),
    override val aggregateId: String,
    override val version: Long,
    override val timestamp: Long = System.currentTimeMillis()
) : CityEvent() {
    override val eventType: String get() = "CityDeleted"
}

