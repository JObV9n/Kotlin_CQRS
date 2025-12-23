package com.jobv9n

import com.jobv9n.commands.*
import com.jobv9n.domain.*
import com.jobv9n.eventsourcing.*
import com.jobv9n.query.CityReadModelRepository
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.sql.DriverManager
import kotlin.test.*

class EventSourcingTest {

    private fun createTestConnection() =
        DriverManager.getConnection("jdbc:h2:mem:test_${System.currentTimeMillis()};DB_CLOSE_DELAY=-1", "root", "")

    @Test
    fun testCityAggregateCreation() {
        val cityId = "test-city-1"
        val aggregate = CityAggregate(cityId, "New York", 8000000)

        assertEquals("New York", aggregate.name)
        assertEquals(8000000, aggregate.population)
        assertFalse(aggregate.isDeleted)
        assertEquals(1, aggregate.getUncommittedEvents().size)

        val event = aggregate.getUncommittedEvents().first() as CityCreatedEvent
        assertEquals("New York", event.name)
        assertEquals(8000000, event.population)
    }

    @Test
    fun testCityAggregateUpdate() {
        val cityId = "test-city-2"
        val aggregate = CityAggregate(cityId, "London", 9000000)

        aggregate.updateCity("London", 9500000)

        assertEquals("London", aggregate.name)
        assertEquals(9500000, aggregate.population)
        assertEquals(2, aggregate.getUncommittedEvents().size)

        val updateEvent = aggregate.getUncommittedEvents()[1] as CityUpdatedEvent
        assertEquals("London", updateEvent.name)
        assertEquals(9500000, updateEvent.population)
    }

    @Test
    fun testCityAggregateDelete() {
        val cityId = "test-city-3"
        val aggregate = CityAggregate(cityId, "Paris", 2200000)

        aggregate.deleteCity()

        assertTrue(aggregate.isDeleted)
        assertEquals(2, aggregate.getUncommittedEvents().size)

        val deleteEvent = aggregate.getUncommittedEvents()[1] as CityDeletedEvent
        assertEquals(cityId, deleteEvent.aggregateId)
    }

    @Test
    fun testEventStoreAppendAndLoad() = runBlocking {
        val connection = createTestConnection()
        val eventStore = SqlEventStore(connection)

        val cityId = "test-city-4"
        val aggregate = CityAggregate(cityId, "Tokyo", 14000000)

        eventStore.appendEvents(cityId, aggregate.getUncommittedEvents(), 0)

        val loadedEvents = eventStore.loadEvents(cityId)
        assertEquals(1, loadedEvents.size)

        connection.close()
    }

    @Test
    fun testAggregateRehydrationFromEvents() = runBlocking {
        val connection = createTestConnection()
        val eventStore = SqlEventStore(connection)

        val cityId = "test-city-5"
        val aggregate = CityAggregate(cityId, "Berlin", 3700000)

        eventStore.appendEvents(cityId, aggregate.getUncommittedEvents(), 0)
        aggregate.markEventsAsCommitted()

        aggregate.updateCity("Berlin", 3800000)
        eventStore.appendEvents(cityId, aggregate.getUncommittedEvents(), 1)
        aggregate.markEventsAsCommitted()

        val rehydratedAggregate = CityAggregate(cityId)
        val events = eventStore.loadEvents(cityId)
        rehydratedAggregate.loadFromHistory(events)

        assertEquals("Berlin", rehydratedAggregate.name)
        assertEquals(3800000, rehydratedAggregate.population)
        assertEquals(2, rehydratedAggregate.getVersion())

        connection.close()
    }

    @Test
    fun testCommandHandler() = runBlocking {
        val connection = createTestConnection()
        val eventStore = SqlEventStore(connection)
        val commandHandler = CityCommandHandler(eventStore)

        // Create city
        val createCommand = CreateCityCommand(name = "Madrid", population = 3300000)
        val cityId = commandHandler.handle(createCommand)

        assertNotNull(cityId)

        // Update city
        val updateCommand = UpdateCityCommand(cityId = cityId, name = "Madrid", population = 3400000)
        commandHandler.handle(updateCommand)

        // Load events
        val events = eventStore.loadEvents(cityId)
        assertEquals(2, events.size)

        // Delete city
        val deleteCommand = DeleteCityCommand(cityId = cityId)
        commandHandler.handle(deleteCommand)

        val allEvents = eventStore.loadEvents(cityId)
        assertEquals(3, allEvents.size)

        connection.close()
    }

    //:GrokAI usage
    @Test
    fun testReadModelProjection() = runBlocking {
        val connection = createTestConnection()
        val eventStore = SqlEventStore(connection)
        val commandHandler = CityCommandHandler(eventStore)
        val readModelRepo = CityReadModelRepository(connection)

        // Create city
        val createCommand = CreateCityCommand(name = "Rome", population = 2800000)
        val cityId = commandHandler.handle(createCommand)

        // Update read model
        val events = eventStore.loadEvents(cityId)
        events.forEach { readModelRepo.applyEvent(it) }

        // Query read model
        val cityReadModel = readModelRepo.findById(cityId)
        assertNotNull(cityReadModel)
        assertEquals("Rome", cityReadModel.name)
        assertEquals(2800000, cityReadModel.population)

        connection.close()
    }

    @Test
    fun testConcurrencyControl() = runBlocking {
        val connection = createTestConnection()
        val eventStore = SqlEventStore(connection)

        val cityId = "test-city-6"
        val aggregate = CityAggregate(cityId, "Vienna", 1900000)

        eventStore.appendEvents(cityId, aggregate.getUncommittedEvents(), 0)

        val aggregate2 = CityAggregate(cityId, "Vienna", 2000000)

        assertFailsWith<ConcurrencyException> {
            eventStore.appendEvents(cityId, aggregate2.getUncommittedEvents(), 0)
        }

        connection.close()
    }

    @Test
    fun testEventHistory() = runBlocking {
        val connection = createTestConnection()
        val eventStore = SqlEventStore(connection)
        val commandHandler = CityCommandHandler(eventStore)

        val createCommand = CreateCityCommand(name = "Amsterdam", population = 850000)
        val cityId = commandHandler.handle(createCommand)

        commandHandler.handle(UpdateCityCommand(cityId, "Amsterdam", 860000))
        commandHandler.handle(UpdateCityCommand(cityId, "Amsterdam", 870000))
        commandHandler.handle(UpdateCityCommand(cityId, "Amsterdam", 880000))

        val events = eventStore.loadEvents(cityId)
        assertEquals(4, events.size)

        assertEquals("CityCreated", events[0].eventType)
        assertEquals("CityUpdated", events[1].eventType)
        assertEquals("CityUpdated", events[2].eventType)
        assertEquals("CityUpdated", events[3].eventType)

        connection.close()
    }
}

