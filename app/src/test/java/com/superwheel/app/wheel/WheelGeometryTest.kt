package com.superwheel.app.wheel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class WheelGeometryTest {
    private val counts = listOf(4, 6, 8, 10, 12)
    private val wheel = WheelGeometry(Point(170f, 220f), 100f)

    @Test
    fun everySupportedSlotMatchesClockwiseCenterAngle() {
        for (count in counts) {
            for (index in 0 until count) {
                val point = wheel.pointAt(index, count, 75f)
                assertEquals("index $index of $count", index, wheel.sectorAt(point, count, true))
            }
        }
    }

    @Test
    fun twelveOClockIsCenteredOnSlotZeroAndWrapsAcrossNorth() {
        for (count in counts) {
            val half = 180.0 / count
            assertEquals(0, wheel.sectorAt(polar(0.0), count, true))
            assertEquals(0, wheel.sectorAt(polar(half - .05), count, true))
            assertEquals(0, wheel.sectorAt(polar(-half + .05), count, true))
            assertEquals(1, wheel.sectorAt(polar(half + .05), count, true))
            assertEquals(count - 1, wheel.sectorAt(polar(-half - .05), count, true))
        }
    }

    @Test
    fun hubIsDeadAndItsEdgeBelongsToTheSector() {
        for (count in counts) {
            assertNull(wheel.sectorAt(wheel.center, count, false))
            assertNull(wheel.sectorAt(polar(0.0, wheel.innerRadius - .5f), count, true))
            assertEquals(0, wheel.sectorAt(polar(0.0, wheel.innerRadius + .5f), count, true))
        }
    }

    @Test
    fun directTapRequiresWheelButDragCanContinueBeyondRim() {
        val pastRim = polar(90.0, 120f)
        assertTrue(wheel.contains(wheel.center))
        assertTrue(wheel.contains(polar(90.0, 100f)))
        assertFalse(wheel.contains(pastRim))
        assertNull(wheel.sectorAt(pastRim, 8, true))
        assertEquals(2, wheel.sectorAt(pastRim, 8, false))
    }

    @Test
    fun anchorsClampAtAllScreenEdgesAndPreserveInterior() {
        val safe = Bounds(5f, 30f, 365f, 746f)
        val radius = 100f
        val padding = 8f
        val positions = mapOf(
            Point(-50f, -50f) to Point(113f, 138f),
            Point(480f, -50f) to Point(257f, 138f),
            Point(-50f, 900f) to Point(113f, 638f),
            Point(480f, 900f) to Point(257f, 638f),
            Point(190f, 400f) to Point(190f, 400f)
        )
        positions.forEach { (anchor, expected) ->
            val result = WheelGeometry.fit(anchor, safe, radius, padding)
            assertEquals(expected, result.center)
            assertEquals(radius, result.radius, 0f)
        }
    }

    @Test
    fun oversizedWheelShrinksToFitShortAxisEvenWithInsets() {
        val safe = Bounds(28f, 50f, 748f, 330f)
        val fitted = WheelGeometry.fit(Point(700f, 15f), safe, 200f, 12f)
        assertEquals(128f, fitted.radius, 0f)
        assertEquals(Point(608f, 190f), fitted.center)
        assertTrue(fitted.center.y + fitted.radius + 12 <= safe.bottom)
    }

    @Test
    fun largestWheelFitsItsGlowAtAnInsetScreenCorner() {
        val safe = Bounds(28f, 45f, 790f, 370f)
        val fitted = WheelGeometry.fitWithGlow(Point(790f, 370f), safe, 500f, 12f)
        val visualRadius = fitted.radius * 1.14f
        assertTrue(fitted.radius > 140f)
        assertTrue(fitted.center.x + visualRadius <= safe.right + .01f)
        assertTrue(fitted.center.y + visualRadius <= safe.bottom + .01f)
        assertTrue(fitted.center.y - visualRadius >= safe.top - .01f)
    }

    @Test
    fun tooSmallViewportDoesNotSelectAnySector() {
        val fitted = WheelGeometry.fit(Point(0f, 0f), Bounds(0f, 0f, 12f, 9f), 30f, 8f)
        assertEquals(0f, fitted.radius, 0f)
        assertNull(fitted.sectorAt(Point(1f, 2f), 8, false))
    }

    @Test
    fun topActionCapsuleIsCenteredAboveWheelWithSafeTopClearance() {
        val safe = Bounds(10f, 30f, 370f, 740f)
        val anchored = WheelGeometry(Point(260f, 420f), 125f)
        val target = requireNotNull(anchored.topActionTarget(safe, 1f))
        assertEquals(190f, (target.button.left + target.button.right) / 2, 0f)
        assertTrue(target.hitArea.top >= safe.top + 6f)
        assertTrue(target.hitArea.bottom < anchored.center.y - anchored.radius * 1.14f)
    }

    @Test
    fun topActionCapsuleFallsBelowWheelAtTopOfScreen() {
        val safe = Bounds(0f, 28f, 360f, 760f)
        val anchored = WheelGeometry.fitForTopAction(Point(180f, safe.top), safe, 140f, 1f)
        val target = requireNotNull(anchored.topActionTarget(safe, 1f))
        assertTrue(target.hitArea.top > anchored.center.y + anchored.radius * 1.14f)
        assertTrue(target.hitArea.bottom <= safe.bottom)
    }

    @Test
    fun topActionHitTargetIncludesSixteenDpPaddingOnAllSides() {
        val safe = Bounds(0f, 24f, 720f, 1480f)
        val target = requireNotNull(WheelGeometry(Point(360f, 820f), 240f).topActionTarget(safe, 2f))
        val button = target.button
        val x = (button.left + button.right) / 2
        val y = (button.top + button.bottom) / 2
        for (point in listOf(
            Point(x, y),
            Point(button.left - 32, y),
            Point(button.right + 32, y),
            Point(x, button.top - 32),
            Point(x, button.bottom + 32)
        )) {
            assertTrue(target.hits(point))
        }
        assertFalse(target.hits(Point(button.left - 33, y)))
        assertFalse(target.hits(Point(x, button.bottom + 33)))
    }

    @Test
    fun largeWheelOnShortLandscapeViewportLeavesUnclippedTopActionTarget() {
        val safe = Bounds(30f, 24f, 780f, 360f)
        for (y in listOf(safe.top, (safe.top + safe.bottom) / 2, safe.bottom)) {
            val anchored = WheelGeometry.fitForTopAction(Point(405f, y), safe, 300f, 1f)
            val target = requireNotNull(anchored.topActionTarget(safe, 1f))
            assertTrue(anchored.radius > 0f)
            assertTrue(Point(target.hitArea.left, target.hitArea.top) in safe)
            assertTrue(Point(target.hitArea.right, target.hitArea.bottom) in safe)
            val glow = anchored.radius * 1.14f
            assertTrue(
                target.hitArea.bottom < anchored.center.y - glow ||
                    target.hitArea.top > anchored.center.y + glow
            )
        }
    }

    @Test
    fun swipeUsesFingerOriginEvenWhenWheelCenterIsClampedAwayFromIcon() {
        val origin = Point(357f, 704f)
        val fitted = WheelGeometry.fitForTopAction(origin, Bounds(0f, 24f, 360f, 740f), 133f, 1f)
        assertTrue(fitted.center.x < origin.x && fitted.center.y < origin.y)
        assertNull(fitted.sectorForSwipe(origin, Point(353f, 704f), 8, 24f))
        assertEquals(0, fitted.sectorForSwipe(origin, Point(357f, 650f), 8, 24f))
        assertEquals(4, fitted.sectorForSwipe(origin, Point(357f, 732f), 8, 24f))
        assertEquals(6, fitted.sectorForSwipe(origin, Point(305f, 704f), 8, 24f))
    }

    private fun polar(degrees: Double, distance: Float = 75f): Point {
        val angle = degrees * PI / 180.0
        return Point(
            wheel.center.x + (sin(angle) * distance).toFloat(),
            wheel.center.y - (cos(angle) * distance).toFloat()
        )
    }
}
