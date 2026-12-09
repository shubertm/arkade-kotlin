package com.arkade.core

import com.arkade.core.events.EventHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/**
 * Extension functions for safely invoking event handlers in coroutine scopes.
 */
object EventHandlingExtensions {
    /**
     * Dispatches [event] concurrently to all [EventHandler] instances in this collection within a [supervisorScope].
     *
     * Catches and suppresses non-cancellation exceptions raised by individual handlers to ensure isolated execution.
     *
     * @param event The event to dispatch.
     */
    suspend fun <Event : Any> Iterable<EventHandler<Event>>.safelyHandleEvent(event: Event) {
        supervisorScope {
            forEach { eventHandler ->
                launch {
                    runCatching {
                        eventHandler.handle(event)
                    }.onFailure { throwable ->
                        if (throwable is CancellationException) throw throwable
                    }
                }
            }
        }
    }
}
