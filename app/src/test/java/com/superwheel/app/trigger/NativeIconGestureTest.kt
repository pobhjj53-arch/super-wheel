package com.superwheel.app.trigger

import com.superwheel.app.trigger.NativeIconGesture.Action
import com.superwheel.app.trigger.NativeIconGesture.Release
import com.superwheel.app.wheel.Bounds
import com.superwheel.app.wheel.Point
import com.superwheel.app.wheel.WheelGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeIconGestureTest {
    private val start = Point(200f, 400f)
    private val north = Point(198f, 340f)
    private val east = Point(265f, 405f)
    private val gesture = NativeIconGesture(touchSlop = 8).apply { setAttached(true) }
    private val geometry = WheelGeometry(start, 100f)
    private val lock = requireNotNull(geometry.topActionTarget(Bounds(0f, 24f, 400f, 800f), 1f))

    @Test
    fun newPressUsesItsOwnDownPointDespiteJitterAndOtherPointers() {
        for (down in listOf(Point(455.25f, 1620f), Point(625f, 1280.75f))) {
            gesture.down(7, down, 1000, 180)
            gesture.move(7, down.copy(x = down.x + 4f), ::sector)
            assertEquals(Action.OPEN_WHEEL, gesture.hold(1180))
            gesture.secondaryDown(8, hitsLock = false)
            assertEquals(down, gesture.origin)
            assertEquals(2, gesture.move(7, down.copy(x = down.x + 90f), ::sector))
            assertEquals(down, gesture.origin)
            gesture.cancel()
        }
    }

    @Test
    fun quickTapOpensSettingsAndCannotExpandAfterRelease() {
        gesture.down(7, start, 1000, 180)
        assertEquals(Release(Action.OPEN_SETTINGS), gesture.up(7, Point(204f, 404f), 1150, sectorAt = ::sector))
        assertEquals(Action.NONE, gesture.hold(1180))
    }

    @Test
    fun holdUsesSelectedThresholdWithoutResettingPointer() {
        for (delay in listOf(140, 180, 300)) {
            gesture.down(7, start, 1000, delay)
            assertEquals(Action.NONE, gesture.hold(1000L + delay - 1))
            assertEquals(Action.OPEN_WHEEL, gesture.hold(1000L + delay))
            assertTrue(gesture.isWheelOpen)
            assertEquals(7, gesture.primaryPointer)
            assertEquals(Action.NONE, gesture.hold(1000L + delay + 1))
            assertEquals(Release(Action.DISMISS), gesture.cancel())
        }
    }

    @Test
    fun primaryFingerSwipesAndReleaseUsesItsFinalSector() {
        hold()
        assertNull(gesture.move(4, north, ::sector))
        assertEquals(0, gesture.move(7, north, ::sector))
        assertEquals(Release(Action.DISMISS, 2), gesture.up(7, east, 1250, sectorAt = ::sector))
        assertFalse(gesture.isWheelOpen)
    }

    @Test
    fun lockingConsumesEveryRemainingPointerBeforeDeliveringLock() {
        hold()
        assertEquals(0, gesture.move(7, north, ::sector))
        val center = Point((lock.button.left + lock.button.right) / 2, lock.button.top)
        assertEquals(Action.NONE, gesture.secondaryDown(7, lock.hits(center)))
        assertEquals(Action.LOCK, gesture.secondaryDown(4, lock.hits(center)))
        assertTrue(gesture.isAttached)
        assertTrue(gesture.isWheelOpen)
        assertNull(gesture.move(7, east, ::sector))
        assertEquals(Release(Action.NONE), gesture.up(7, east, 1250, true, ::sector))
        assertEquals(Action.NONE, gesture.secondaryDown(8, true))
        assertEquals(Release(Action.NONE), gesture.up(8, east, 1251, true, ::sector))
        assertEquals(Release(Action.LOCK), gesture.up(4, east, 1252, sectorAt = ::sector))
        assertEquals(Release(Action.NONE), gesture.up(7, east, 1253, sectorAt = ::sector))
    }

    @Test
    fun secondFingerOutsideLockDoesNotChangePrimaryGesture() {
        hold()
        assertEquals(Action.NONE, gesture.secondaryDown(4, lock.hits(east)))
        assertEquals(Release(Action.NONE), gesture.up(4, north, 1200, true, ::sector))
        assertEquals(Release(Action.DISMISS, 2), gesture.up(7, east, 1220, sectorAt = ::sector))
    }

    @Test
    fun anchorRemovalCancelsAndRequiresReattachBeforeNextPress() {
        hold()
        assertEquals(Action.DETACH, gesture.setAttached(false))
        assertEquals(Release(Action.NONE), gesture.up(7, east, 1250, sectorAt = ::sector))
        gesture.down(9, start, 1300, 180)
        assertEquals(Action.NONE, gesture.hold(1480))
        gesture.setAttached(true)
        gesture.down(9, start, 2000, 180)
        assertEquals(Release(Action.OPEN_SETTINGS), gesture.up(9, start, 2090, sectorAt = ::sector))
    }

    @Test
    fun slidingTooEarlyCannotOpenSettingsOrWheelEvenAfterReturningToIcon() {
        gesture.down(7, start, 1000, 180)
        assertNull(gesture.move(7, east, ::sector))
        assertNull(gesture.move(7, start, ::sector))
        assertEquals(Action.NONE, gesture.hold(1180))
        assertEquals(Release(Action.NONE), gesture.up(7, start, 1200, sectorAt = ::sector))
    }

    @Test
    fun releasingInsideDeadZoneDismissesWithoutLaunch() {
        hold()
        assertEquals(Release(Action.DISMISS), gesture.up(7, start, 1200, sectorAt = ::sector))
    }

    @Test
    fun primaryReleaseKeepsItsSelectionAndBlocksNewPressUntilDrainEnds() {
        hold()
        gesture.secondaryDown(4, false)
        assertEquals(Release(Action.NONE), gesture.up(7, north, 1210, true, ::sector))
        gesture.down(9, start, 1220, 180)
        assertNull(gesture.primaryPointer)
        assertNull(gesture.move(4, east, ::sector))
        assertEquals(Release(Action.DISMISS, 0), gesture.up(4, east, 1240, sectorAt = ::sector))
        gesture.down(9, start, 1241, 180)
        assertEquals(Release(Action.OPEN_SETTINGS), gesture.up(9, start, 1290, sectorAt = ::sector))
    }

    @Test
    fun upAtThresholdIsLongPressEvenWhenHoldCallbackHasNotRun() {
        gesture.down(7, start, 1000, 180)
        assertEquals(Release(Action.DISMISS), gesture.up(7, start, 1180, sectorAt = ::sector))
        assertEquals(Action.NONE, gesture.hold(1181))
        gesture.down(7, start, 2000, 180)
        assertEquals(Release(Action.DISMISS, 2), gesture.up(7, east, 2181, sectorAt = ::sector))
    }

    @Test
    fun hidingDuringDrainDiscardsPendingLaunch() {
        hold()
        gesture.secondaryDown(4, false)
        assertEquals(Release(Action.NONE), gesture.up(7, north, 1210, true, ::sector))
        gesture.setAttached(false)
        assertEquals(Release(Action.NONE), gesture.cancel())
        gesture.setAttached(true)
        gesture.down(9, start, 1241, 180)
        assertEquals(Release(Action.OPEN_SETTINGS), gesture.up(9, start, 1290, sectorAt = ::sector))
    }

    private fun sector(origin: Point, pointer: Point): Int? =
        geometry.sectorForSwipe(origin, pointer, 8, density = 1f, screenLeft = 0f, screenRight = 360f)

    private fun hold() {
        gesture.down(7, start, 1000, 180)
        assertEquals(Action.OPEN_WHEEL, gesture.hold(1180))
    }
}
