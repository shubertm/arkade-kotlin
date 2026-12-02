package com.arkade.core

import com.arkade.core.events.EventHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

object EventHandlingExtensions {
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
