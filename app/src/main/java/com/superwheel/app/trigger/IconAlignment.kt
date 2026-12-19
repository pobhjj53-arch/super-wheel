package com.superwheel.app.trigger

import kotlin.math.roundToInt

// A labelled launcher cell includes a caption and gap. Cap the correction for tall grids.
internal fun iconCaptionOffset(width: Int, height: Int, density: Float, labelled: Boolean): Int =
    if (!labelled) 0 else minOf((height - width).coerceAtLeast(0) / 2, (13.5f * density).roundToInt())

// Touch ownership follows the launcher cell. Only the wheel artwork is shifted for the caption.
internal data class IconTarget(
    val left: Int, val top: Int, val right: Int, val bottom: Int,
    val centerX: Float, val centerY: Float
)

internal fun iconTarget(left: Int, top: Int, width: Int, height: Int, density: Float, labelled: Boolean): IconTarget {
    // Bound unusually large nodes (e.g. launcher search rows) without covering adjacent cells.
    val w = minOf(width, (112 * density).roundToInt())
    val h = minOf(height, (160 * density).roundToInt())
    val x = left + (width - w) / 2
    val y = top + (height - h) / 2
    return IconTarget(x, y, x + w, y + h, left + width / 2f,
        top + height / 2f - iconCaptionOffset(width, height, density, labelled))
}
