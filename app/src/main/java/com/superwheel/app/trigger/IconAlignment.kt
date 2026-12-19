package com.superwheel.app.trigger

import kotlin.math.roundToInt

// Launcher bounds determine touch ownership only. The first pointer owns the wheel center.
internal data class IconTarget(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun iconTarget(left: Int, top: Int, width: Int, height: Int, density: Float): IconTarget {
    // Bound unusually large nodes (e.g. launcher search rows) without covering adjacent cells.
    val w = minOf(width, (112 * density).roundToInt())
    val h = minOf(height, (160 * density).roundToInt())
    val x = left + (width - w) / 2
    val y = top + (height - h) / 2
    return IconTarget(x, y, x + w, y + h)
}
