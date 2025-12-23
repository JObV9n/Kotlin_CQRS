package com.jobv9n.domain

import com.jobv9n.eventsourcing.AggregateRoot
import com.jobv9n.eventsourcing.DomainEvent

class CityAggregate : AggregateRoot {
    var name: String? = null
        private set

    var population: Int = 0
        private set

    var isDeleted: Boolean = false
        private set

    // Create new city
    constructor(id: String, name: String, population: Int) : super(id) {
        val event = CityCreatedEvent(
            aggregateId = id,
            name = name,
            population = population,
            version = getNextVersion()
        )
        applyNewEvent(event)
    }

    // Reconstruct from events
    constructor(id: String) : super(id)

    fun updateCity(name: String, population: Int) {
        if (isDeleted) {
            throw IllegalStateException("Cannot update deleted city")
        }

        val event = CityUpdatedEvent(
            aggregateId = id,
            name = name,
            population = population,
            version = getNextVersion()
        )
        applyNewEvent(event)
    }

    fun deleteCity() {
        if (isDeleted) {
            throw IllegalStateException("City already deleted")
        }

        val event = CityDeletedEvent(
            aggregateId = id,
            version = getNextVersion()
        )
        applyNewEvent(event)
    }

    override fun applyEvent(event: DomainEvent) {
        when (event) {
            is CityCreatedEvent -> {
                name = event.name
                population = event.population
                isDeleted = false
            }
            is CityUpdatedEvent -> {
                name = event.name
                population = event.population
            }
            is CityDeletedEvent -> {
                isDeleted = true
            }
        }
    }

    fun toCity(): City {
        if (isDeleted) {
            throw IllegalStateException("City is deleted")
        }
        return City(
            name = name ?: throw IllegalStateException("City name not set"),
            population = population
        )
    }
}

@kotlinx.serialization.Serializable
data class City(
    val id: String? = null,
    val name: String,
    val population: Int
)

