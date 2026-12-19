package com.superwheel.app.trigger

import kotlin.math.roundToInt

// A labelled launcher cell includes a caption and gap. Cap the correction for tall grids.
internal fun iconCaptionOffset(width: Int, height: Int, density: Float, labelled: Boolean): Int =
    if (!labelled) 0 else minOf((height - width).coerceAtLeast(0) / 2, (13.5f * density).roundToInt())
