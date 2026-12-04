package com.example.dynamicisland

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class IslandStateManager(private val onState: (IslandEvent, IslandEvent?) -> Unit) {
    private val events = ConcurrentHashMap<String, IslandEvent>()
    private val versions = ConcurrentHashMap<String, Long>()
    private val sequence = AtomicLong()
    private val handler = Handler(Looper.getMainLooper())

    fun publish(key: String, event: IslandEvent) {
        val version = sequence.incrementAndGet()
        versions[key] = version
        events[key] = event
        emit()
        if (event.expiresAt > 0L) {
            val delay = (event.expiresAt - System.currentTimeMillis()).coerceAtLeast(1L)
            handler.postDelayed({
                if (versions[key] == version) {
                    versions.remove(key)
                    events.remove(key)
                    emit()
                }
            }, delay)
        }
    }

    fun remove(key: String) {
        versions.remove(key)
        events.remove(key)
        emit()
    }

    fun clear() {
        versions.clear()
        events.clear()
        emit()
    }

    fun current(): Pair<IslandEvent, IslandEvent?> {
        val sorted = events.values.sortedByDescending { priority(it.mode).value }
        return (sorted.firstOrNull() ?: IslandEvent(IslandMode.IDLE)) to sorted.getOrNull(1)
    }

    private fun emit() {
        val (primary, secondary) = current()
        onState(primary, secondary)
    }

    private fun priority(mode: IslandMode) = when (mode) {
        IslandMode.CALL -> IslandPriority.CALL
        IslandMode.MESSAGE, IslandMode.BATTERY, IslandMode.RINGER, IslandMode.FLASHLIGHT,
        IslandMode.BLUETOOTH, IslandMode.SCREEN_RECORDING, IslandMode.HOTSPOT -> IslandPriority.ALERT
        IslandMode.TIMER -> IslandPriority.TIMER
        IslandMode.MEDIA -> IslandPriority.MEDIA
        IslandMode.IDLE -> IslandPriority.IDLE
    }
}
