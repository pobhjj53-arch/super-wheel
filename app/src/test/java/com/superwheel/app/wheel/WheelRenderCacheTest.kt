package com.superwheel.app.wheel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class WheelRenderCacheTest {
    @Test
    fun repeatedLayoutReusesTextAndDirectionsUntilTheirInputsChange() {
        val cache = WheelRenderCache<Any>()
        val firstLabels = List(8) { "App $it" }
        cache.update(8, firstLabels, 1f, ::Any)
        val firstText = cache.text
        val firstDirections = cache.directions
        cache.update(8, firstLabels.toList(), 1f) { error("unchanged input should reuse cached text") }
        assertSame(firstText, cache.text)
        assertSame(firstDirections, cache.directions)
        cache.update(8, firstLabels, 1.2f, ::Any)
        assertNotSame(firstText, cache.text)
        assertSame(firstDirections, cache.directions)
        val scaledText = cache.text
        cache.update(8, listOf("Renamed") + firstLabels.drop(1), 1.2f, ::Any)
        assertNotSame(scaledText, cache.text)
        cache.update(12, List(12) { null }, 1.2f, ::Any)
        assertNotSame(firstDirections, cache.directions)
        assertEquals(12, cache.directions.count)
    }

    @Test
    fun directionsMatchSectorCentersAndBoundaryRadius() {
        val count = 8
        val directions = WheelDirections(count)
        val geometry = WheelGeometry(Point(0f, 0f), 100f)
        for (index in 0 until count) {
            val center = geometry.pointAt(index, count, 1f)
            assertEquals(center.x, directions.centerX[index], 0.0001f)
            assertEquals(center.y, directions.centerY[index], 0.0001f)
            val x = directions.dividerX[index]
            val y = directions.dividerY[index]
            assertEquals(1f, x * x + y * y, 0.0001f)
        }
    }

    @Test
    fun shorteningKeepsWholeUnicodeCodePoints() {
        assertEquals("四字", fitWheelLabel("四字", 2f) { it.length.toFloat() })
        assertEquals("😀…", fitWheelLabel("😀😀😀😀😀😀", 2f) { it.codePointCount(0, it.length).toFloat() })
    }
}
