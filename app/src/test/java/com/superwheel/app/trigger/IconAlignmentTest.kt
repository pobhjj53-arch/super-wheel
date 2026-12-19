package com.superwheel.app.trigger

import org.junit.Assert.assertEquals
import org.junit.Test

class IconAlignmentTest {
    @Test fun entireK30CellRemainsTouchableIncludingCaptionAndPadding() {
        assertEquals(IconTarget(437, 1256, 644, 1639), iconTarget(437, 1256, 207, 383, 2.75f))
    }

    @Test fun oversizedLauncherNodesAreCapped() {
        assertEquals(IconTarget(94, 20, 206, 180), iconTarget(0, 0, 300, 200, 1f))
    }
}
