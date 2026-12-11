package com.superwheel.app.trigger

internal class HomeSettleDebounce {
    private var firstEventAt: Long? = null
    var dueAt: Long = 0L
        private set

    fun onTransition(now: Long) {
        val start = firstEventAt ?: now.also { firstEventAt = it }
        dueAt = minOf(now + 140L, start + 420L)
    }

    fun reset() {
        firstEventAt = null
        dueAt = 0L
    }
}
