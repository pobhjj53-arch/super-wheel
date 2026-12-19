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
        assertEquals(anchored.center.x, (target.button.left + target.button.right) / 2, 0f)
        assertTrue(target.hitArea.top >= safe.top + 6f)
        assertTrue(target.hitArea.bottom < anchored.center.y - anchored.radius * 1.14f)
    }

    @Test
    fun topActionClampsOnBothSidesWithMarginForItsFullHitArea() {
        val safe = Bounds(30f, 20f, 790f, 360f)
        val left = requireNotNull(WheelGeometry(Point(50f, 220f), 65f).topActionTarget(safe, 1f))
        val right = requireNotNull(WheelGeometry(Point(770f, 220f), 65f).topActionTarget(safe, 1f))
        assertEquals(36f, left.hitArea.left, 0f)
        assertEquals(784f, right.hitArea.right, 0f)
        assertNull(WheelGeometry(Point(60f, 220f), 65f).topActionTarget(safe.copy(right = 161f), 1f))
    }

    @Test
    fun reachableRadiusCapsPhysicalSizeBeforeApplyingUserScale() {
        assertEquals(504f, WheelGeometry.reachableRadius(900f, 3f, 80), 0f)
        assertEquals(420f, WheelGeometry.reachableRadius(900f, 2f, 100), 0f)
        assertEquals(120f, WheelGeometry.reachableRadius(150f, 2f, 80), 0f)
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
    fun k30PressesKeepExactCentersAndFitTheVisibleRing() {
        val safe = Bounds(0f, 77f, 1080f, 2268f)
        for (x in listOf(437f, 540.5f, 643f)) {
            for (y in listOf(1256f, 1410.5f, 1545f, 1638f)) {
                val down = Point(x, y)
                val result = WheelGeometry.atTouch(down, safe, 540f, 2.75f)
                assertEquals(down, result.center)
                assertTrue(result.radius > 400f)
                assertTrue(x - result.radius >= 0 && x + result.radius <= 1080)
                assertTrue(result.topActionTarget(safe, 2.75f) != null)
                assertEquals(324f, WheelGeometry.atTouch(down, safe, 324f, 2.75f).radius, 0f)
            }
        }
    }

    @Test
    fun landscapeReservesLockSpaceWithoutShiftingTheFinger() {
        val safe = Bounds(30f, 24f, 780f, 360f)
        val down = Point(405f, 192f)
        val result = WheelGeometry.atTouch(down, safe, 168f, 1f)
        assertEquals(down, result.center)
        assertTrue(result.radius > 0f)
        assertTrue(result.topActionTarget(safe, 1f) != null)
    }

    @Test
    fun swipeUsesFingerOriginEvenAtTheScreenEdge() {
        val origin = Point(357f, 704f)
        val fitted = WheelGeometry.atTouch(origin, Bounds(0f, 24f, 360f, 740f), 133f, 1f)
        assertEquals(origin, fitted.center)
        assertTrue(fitted.radius > 0f)
        assertNull(fitted.sectorForSwipe(origin, Point(353f, 704f), 8, 1f, 0f, 360f))
        assertEquals(0, fitted.sectorForSwipe(origin, Point(357f, 650f), 8, 1f, 0f, 360f))
        assertEquals(4, fitted.sectorForSwipe(origin, Point(357f, 732f), 8, 1f, 0f, 360f))
        assertEquals(6, fitted.sectorForSwipe(origin, Point(305f, 704f), 8, 1f, 0f, 360f))
    }

    @Test
    fun swipeDeadZoneShrinksOnlyWhenMovingOutwardFromWithin48DpOfEitherEdge() {
        fun swipe(x: Float, dx: Float, dy: Float = 0f): Int? =
            WheelGeometry.sectorForSwipe(Point(x, 0f), Point(x + dx, dy), 8, 2f, 10f, 730f)

        assertNull(swipe(60f, -30f)) // 15dp is still inside the dead zone
        assertEquals(6, swipe(60f, -31f))
        assertEquals(2, swipe(680f, 31f))
        assertNull(swipe(60f, 31f))
        assertNull(swipe(680f, -31f))
        assertNull(swipe(60f, 0f, 31f))
        assertNull(swipe(106f, -31f)) // Exactly 48dp from the left edge
        assertNull(swipe(634f, 31f)) // Exactly 48dp from the right edge
        assertNull(swipe(360f, 48f))
        assertEquals(2, swipe(360f, 49f))
    }

    private fun polar(degrees: Double, distance: Float = 75f): Point {
        val angle = degrees * PI / 180.0
        return Point(
            wheel.center.x + (sin(angle) * distance).toFloat(),
            wheel.center.y - (cos(angle) * distance).toFloat()
        )
    }
}
