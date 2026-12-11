package com.superwheel.app.wheel

import android.graphics.Color
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

internal fun WindowManager.wheelBlurRadius(density: Float): Int =
    if (Build.VERSION.SDK_INT >= 31 && isCrossWindowBlurEnabled) (26 * density).roundToInt() else 0

internal fun WindowManager.LayoutParams.setWheelBlur(radius: Int) {
    if (Build.VERSION.SDK_INT >= 31) {
        flags = if (radius > 0) flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        else flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        blurBehindRadius = radius
    }
}

internal fun wheelScrim(blurred: Boolean, fromAppPreview: Boolean = false): Int {
    val alpha = when {
        fromAppPreview -> if (blurred) 92 else 156
        blurred -> 42
        else -> 108
    }
    return Color.argb(alpha, 10, 26, 24)
}

internal fun View.wheelStartHaptic() = performHapticFeedback(
    if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.LONG_PRESS
)

internal fun View.wheelTickHaptic() = performHapticFeedback(
    if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
)

internal fun View.wheelConfirmHaptic() = performHapticFeedback(
    if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
)
