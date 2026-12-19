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
}
