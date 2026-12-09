package com.superwheel.app.trigger

import com.superwheel.app.wheel.Point

/** Owns the first finger from down through release, independently of window size and pointer order. */
internal class NativeIconGesture(touchSlop: Int) {
    enum class Action { NONE, OPEN_SETTINGS, OPEN_WHEEL, LOCK, DISMISS, DETACH }

    data class Release(val action: Action, val sector: Int? = null)

    private enum class Phase { IDLE, PRESSED, CANCELLED, OPEN }

    private val slopSquared = touchSlop.toFloat() * touchSlop
    private var phase = Phase.IDLE
    private var origin = Point(0f, 0f)
    private var holdAt = 0L
    var primaryPointer: Int? = null
        private set
    var isAttached: Boolean = false
        private set
    val isWheelOpen get() = phase == Phase.OPEN
    val isHoldingForWheel get() = phase == Phase.PRESSED

    fun setAttached(attached: Boolean): Action {
        if (attached == isAttached) return Action.NONE
        isAttached = attached
        if (attached) return Action.NONE
        reset()
        return Action.DETACH
    }

    fun down(pointer: Int, point: Point, time: Long, holdMs: Int) {
        if (!isAttached || phase != Phase.IDLE) return
        primaryPointer = pointer
        origin = point
        holdAt = time + holdMs
        phase = Phase.PRESSED
    }

    fun hold(time: Long): Action {
        if (phase != Phase.PRESSED || time < holdAt) return Action.NONE
        phase = Phase.OPEN
        return Action.OPEN_WHEEL
    }

    fun move(pointer: Int, point: Point, sectorAt: (Point, Point) -> Int?): Int? {
        if (pointer != primaryPointer) return null
        if (phase == Phase.PRESSED && beyondSlop(point)) phase = Phase.CANCELLED
        return if (isWheelOpen) sectorAt(origin, point) else null
    }

    fun secondaryDown(pointer: Int, hitsLock: Boolean): Action {
        if (primaryPointer == null || pointer == primaryPointer) return Action.NONE
        if (phase == Phase.PRESSED) phase = Phase.CANCELLED
        if (!isWheelOpen || !hitsLock) return Action.NONE
        setAttached(false)
        return Action.LOCK
    }

    fun up(pointer: Int, point: Point, time: Long, sectorAt: (Point, Point) -> Int?): Release {
        if (pointer != primaryPointer) return Release(Action.NONE)
        val result = when {
            isWheelOpen -> Release(Action.DISMISS, sectorAt(origin, point))
            phase == Phase.PRESSED && time < holdAt && !beyondSlop(point) -> Release(Action.OPEN_SETTINGS)
            else -> Release(Action.NONE)
        }
        reset()
        return result
    }

    fun cancel(): Action {
        val action = if (isWheelOpen) Action.DISMISS else Action.NONE
        reset()
        return action
    }

    private fun beyondSlop(point: Point): Boolean {
        val dx = point.x - origin.x
        val dy = point.y - origin.y
        return dx * dx + dy * dy > slopSquared
    }

    private fun reset() {
        primaryPointer = null
        phase = Phase.IDLE
    }
}
