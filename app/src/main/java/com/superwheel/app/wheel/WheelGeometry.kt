package com.superwheel.app.wheel

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

data class Point(val x: Float, val y: Float)

enum class TopAction(val label: String, val description: String) {
    SETTINGS("设置", "超级轮盘设置"), LOCK("锁定", "锁定桌面轮盘")
}

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = (right - left).coerceAtLeast(0f)
    val height get() = (bottom - top).coerceAtLeast(0f)
    operator fun contains(point: Point): Boolean =
        point.x in left..right && point.y in top..bottom

    fun outset(amount: Float) = Bounds(left - amount, top - amount, right + amount, bottom + amount)
}

data class WheelCapsuleTarget(val button: Bounds, val hitArea: Bounds) {
    fun hits(point: Point) = point in hitArea
}

data class WheelGeometry(val center: Point, val radius: Float, val hubRatio: Float = .405f) {
    val innerRadius get() = radius * hubRatio

    fun contains(point: Point): Boolean =
        radius > 0f && hypot(point.x - center.x, point.y - center.y) <= radius

    fun sectorAt(point: Point, count: Int, limitToWheel: Boolean): Int? {
        if (radius <= 0f || count <= 0) return null
        val dx = point.x - center.x
        val dy = point.y - center.y
        val distance = hypot(dx, dy)
        if (distance < innerRadius || (limitToWheel && distance > radius)) return null
        return sectorInDirection(dx, dy, count)
    }

    /** Resolve the swipe from the original down event throughout window expansion. */
    fun sectorForSwipe(
        start: Point, current: Point, count: Int, density: Float, screenLeft: Float, screenRight: Float
    ): Int? {
        if (radius <= 0f) return null
        return Companion.sectorForSwipe(start, current, count, density, screenLeft, screenRight)
    }

    fun pointAt(index: Int, count: Int, distance: Float): Point {
        val angle = index * 2.0 * PI / count
        return Point(
            center.x + (sin(angle) * distance).toFloat(),
            center.y - (cos(angle) * distance).toFloat()
        )
    }

    /**
     * Places the lock or settings capsule above the wheel's glow, or below when above does not fit.
     */
    fun topActionTarget(safe: Bounds, density: Float): WheelCapsuleTarget? {
        val hitHalfWidth = (CAPSULE_WIDTH / 2 + CAPSULE_TOUCH_PADDING) * density
        val hitHalfHeight = (CAPSULE_HEIGHT / 2 + CAPSULE_TOUCH_PADDING) * density
        val margin = CAPSULE_EDGE_MARGIN * density
        if (radius <= 0f || safe.width < 2 * (hitHalfWidth + margin)) return null
        val visualRadius = radius * (1 + GLOW_OUTSET_RATIO)
        val top = center.y - visualRadius
        val bottom = center.y + visualRadius
        val clear = hitHalfHeight + CAPSULE_GAP * density
        val above = top - clear
        val below = bottom + clear
        val x = center.x.coerceIn(safe.left + margin + hitHalfWidth, safe.right - margin - hitHalfWidth)
        val y = when {
            above - hitHalfHeight >= safe.top + margin -> above
            below + hitHalfHeight <= safe.bottom - margin -> below
            else -> return null
        }
        val halfWidth = CAPSULE_WIDTH / 2 * density
        val halfHeight = CAPSULE_HEIGHT / 2 * density
        val button = Bounds(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
        return WheelCapsuleTarget(button, button.outset(CAPSULE_TOUCH_PADDING * density))
    }

    companion object {
        internal fun sectorForSwipe(
            start: Point, current: Point, count: Int, density: Float, screenLeft: Float, screenRight: Float
        ): Int? {
            if (count <= 0) return null
            val dx = current.x - start.x
            val dy = current.y - start.y
            val edgeDistance = 48f * density
            val towardsEdge = (dx < 0f && start.x - screenLeft < edgeDistance) ||
                (dx > 0f && screenRight - start.x < edgeDistance)
            val deadZone = (if (towardsEdge) 15f else 24f) * density
            if (hypot(dx, dy) <= deadZone) return null
            return sectorInDirection(dx, dy, count)
        }

        internal fun reachableRadius(edge: Float, density: Float, size: Int): Float =
            min(edge, 210f * density) * size / 100f

        private fun sectorInDirection(dx: Float, dy: Float, count: Int): Int {
            val angle = atan2(dx.toDouble(), -dy.toDouble()) * 180 / PI
            val slice = 360.0 / count
            return floor(((angle + slice / 2 + 360) % 360) / slice).toInt()
        }

        private const val GLOW_OUTSET_RATIO = .14f
        private const val CAPSULE_WIDTH = 88f
        private const val CAPSULE_HEIGHT = 36f
        private const val CAPSULE_TOUCH_PADDING = 16f
        private const val CAPSULE_GAP = 10f
        private const val CAPSULE_EDGE_MARGIN = 6f

        /** Desktop long presses must never translate the hub away from the first pointer. */
        fun atTouch(origin: Point, safe: Bounds, radius: Float, density: Float): WheelGeometry {
            val horizontal = min(origin.x - safe.left, safe.right - origin.x)
            val above = origin.y - safe.top
            val below = safe.bottom - origin.y
            // Let the glow overhang before shrinking the ring. At the very edge, keep the
            // icons legible and accept clipping rather than moving the swipe origin.
            val room = minOf(horizontal, above, below) - 2f * density
            val ring = min(radius, room.coerceAtLeast(88f * density))
            val reserve = (CAPSULE_HEIGHT + 2 * CAPSULE_TOUCH_PADDING + CAPSULE_GAP + CAPSULE_EDGE_MARGIN + 1) * density
            val withLock = (maxOf(above, below) - reserve) / (1 + GLOW_OUTSET_RATIO)
            val actual = if (withLock > 0f) min(ring, withLock) else ring
            return WheelGeometry(origin, actual.coerceAtLeast(0f))
        }

        fun fitForTopAction(anchor: Point, safe: Bounds, radius: Float, density: Float): WheelGeometry {
            val first = fitWithGlow(anchor, safe, radius, 13 * density)
            if (first.topActionTarget(safe, density) != null) return first
            val above = anchor.y >= (safe.top + safe.bottom) / 2
            val reserve = (CAPSULE_HEIGHT + CAPSULE_TOUCH_PADDING * 2 + CAPSULE_GAP + CAPSULE_EDGE_MARGIN + 2) * density
            if (safe.height <= reserve + 26 * density) return first
            val inset = if (above) {
                safe.copy(top = safe.top + reserve)
            } else {
                safe.copy(bottom = safe.bottom - reserve)
            }
            return fitWithGlow(anchor, inset, radius, 13 * density)
        }

        fun fitWithGlow(anchor: Point, bounds: Bounds, radius: Float, minPadding: Float, hubRatio: Float = .405f): WheelGeometry {
            val maxRadius = min(bounds.width, bounds.height) / (2f * (1 + GLOW_OUTSET_RATIO))
            val requested = radius.coerceAtMost(maxRadius)
            return fit(anchor, bounds, requested, maxOf(minPadding, requested * GLOW_OUTSET_RATIO), hubRatio)
        }

        fun fit(anchor: Point, bounds: Bounds, radius: Float, padding: Float, hubRatio: Float = .405f): WheelGeometry {
            val maxRadius = (min(bounds.width, bounds.height) / 2f - padding).coerceAtLeast(0f)
            val actual = radius.coerceIn(0f, maxRadius)
            val inset = actual + padding
            fun constrain(value: Float, start: Float, end: Float): Float =
                if (end - start < 2 * inset) (start + end) / 2 else value.coerceIn(start + inset, end - inset)
            return WheelGeometry(
                Point(constrain(anchor.x, bounds.left, bounds.right), constrain(anchor.y, bounds.top, bounds.bottom)),
                actual,
                hubRatio
            )
        }
    }
}
