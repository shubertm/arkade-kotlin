package com.arkade.core.events

/**
 * Interface for handling asynchronous domain events.
 *
 * @param Event The event type handled by this interface.
 */
interface EventHandler<Event> {
    /**
     * Handles the given [event].
     *
     * @param event The event instance to process.
     */
    suspend fun handle(event: Event)
}
