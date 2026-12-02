package com.arkade.core.events

interface EventHandler<Event> {
    suspend fun handle(event: Event)
}
