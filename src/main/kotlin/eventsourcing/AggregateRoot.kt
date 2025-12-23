package com.jobv9n.eventsourcing

abstract class AggregateRoot {
    val id: String
    private var version: Long = 0
    private val uncommittedEvents = mutableListOf<DomainEvent>()

    constructor(id: String) {
        this.id = id
    }

    fun getVersion(): Long = version

    fun getUncommittedEvents(): List<DomainEvent> = uncommittedEvents.toList()

    fun markEventsAsCommitted() {
        uncommittedEvents.clear()
    }

    protected fun applyNewEvent(event: DomainEvent) {
        applyEvent(event)
        version = event.version
        uncommittedEvents.add(event)
    }


    fun applyEventFromHistory(event: DomainEvent) {
        applyEvent(event)
        version = event.version
    }

    protected abstract fun applyEvent(event: DomainEvent)

    fun loadFromHistory(events: List<DomainEvent>) {
        events.forEach { event ->
            applyEventFromHistory(event)
        }
    }

    protected fun getNextVersion(): Long = version + 1
}

