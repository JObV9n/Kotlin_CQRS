package com.jobv9n.commands

import com.jobv9n.domain.CityAggregate
import com.jobv9n.eventsourcing.EventStore

class CityCommandHandler(private val eventStore: EventStore) {

    suspend fun handle(command: CreateCityCommand): String {
        // Create new aggregate
        val aggregate = CityAggregate(
            id = command.cityId,
            name = command.name,
            population = command.population
        )

        // Save events
        eventStore.appendEvents(
            aggregateId = aggregate.id,
            events = aggregate.getUncommittedEvents(),
            expectedVersion = 0
        )

        aggregate.markEventsAsCommitted()
        return aggregate.id
    }

    suspend fun handle(command: UpdateCityCommand) {
        // Load aggregate from event store
        val events = eventStore.loadEvents(command.cityId)
        if (events.isEmpty()) {
            throw IllegalArgumentException("City with id ${command.cityId} not found")
        }

        val aggregate = CityAggregate(command.cityId)
        aggregate.loadFromHistory(events)

        val versionBeforeUpdate = aggregate.getVersion()

        aggregate.updateCity(command.name, command.population)

        // Save new events
        eventStore.appendEvents(
            aggregateId = aggregate.id,
            events = aggregate.getUncommittedEvents(),
            expectedVersion = versionBeforeUpdate
        )

        aggregate.markEventsAsCommitted()
    }

    suspend fun handle(command: DeleteCityCommand) {
        // Load aggregate from event store
        val events = eventStore.loadEvents(command.cityId)
        if (events.isEmpty()) {
            throw IllegalArgumentException("City with id ${command.cityId} not found")
        }

        val aggregate = CityAggregate(command.cityId)
        aggregate.loadFromHistory(events)

        // Store version before applying new events
        val versionBeforeDelete = aggregate.getVersion()

        // Execute command
        aggregate.deleteCity()

        // Save new events
        eventStore.appendEvents(
            aggregateId = aggregate.id,
            events = aggregate.getUncommittedEvents(),
            expectedVersion = versionBeforeDelete
        )

        aggregate.markEventsAsCommitted()
    }
}

