package com.superwheel.app.trigger

import org.junit.Assert.assertEquals
import org.junit.Test

class IconAlignmentTest {
    @Test fun launcher3CaptionOnK30() {
        assertEquals(1410, 1447 - iconCaptionOffset(207, 383, 2.75f, true))
    }

    @Test fun shortOrUnlabelledCells() {
        assertEquals(0, iconCaptionOffset(128, 128, 2f, true))
        assertEquals(0, iconCaptionOffset(128, 190, 2f, false))
        assertEquals(6, iconCaptionOffset(128, 140, 2f, true))
    }

    @Test fun entireK30CellRemainsTouchableIncludingCaptionAndPadding() {
        val target = iconTarget(437, 1256, 207, 383, 2.75f, true)
        assertEquals(IconTarget(437, 1256, 644, 1639, 540.5f, 1410.5f), target)
        assertEquals(target.copy(centerY = 1447.5f), iconTarget(437, 1256, 207, 383, 2.75f, false))
    }

    @Test fun oversizedLauncherNodesAreCapped() {
        assertEquals(IconTarget(94, 20, 206, 180, 150f, 100f), iconTarget(0, 0, 300, 200, 1f, true))
    }
}
