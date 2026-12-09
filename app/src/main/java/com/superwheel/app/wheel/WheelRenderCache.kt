package com.superwheel.app.wheel

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Directions in normalized wheel coordinates, shared by dividers, slots and hub markers. */
internal class WheelDirections(val count: Int) {
    val sweep = 360f / count
    val centerX = FloatArray(count)
    val centerY = FloatArray(count)
    val dividerX = FloatArray(count)
    val dividerY = FloatArray(count)

    init {
        for (index in 0 until count) {
            val center = (angle(index) * PI / 180)
            val divider = ((angle(index) - sweep / 2) * PI / 180)
            centerX[index] = cos(center).toFloat()
            centerY[index] = sin(center).toFloat()
            dividerX[index] = cos(divider).toFloat()
            dividerY[index] = sin(divider).toFloat()
        }
    }

    fun angle(index: Int) = index * sweep - 90f
}

internal class WheelRenderCache<T> {
    var directions = WheelDirections(8)
        private set
    private var labels = emptyList<String?>()
    private var fontScale = Float.NaN
    var text: T? = null
        private set

    fun update(count: Int, labels: List<String?>, fontScale: Float, buildText: () -> T) {
        val countChanged = count != directions.count
        if (countChanged) directions = WheelDirections(count)
        if (text == null || countChanged || this.labels != labels || this.fontScale != fontScale) {
            this.labels = labels
            this.fontScale = fontScale
            text = buildText()
        }
    }
}

internal fun fitWheelLabel(label: String, maxWidth: Float, measure: (String) -> Float): String {
    val points = label.codePointCount(0, label.length)
    var length = label.offsetByCodePoints(0, minOf(points, 5))
    var display = if (length == label.length) label else label.substring(0, length) + "…"
    while (length > 0 && measure(display) > maxWidth) {
        length = label.offsetByCodePoints(length, -1)
        display = label.substring(0, length) + "…"
    }
    return display
}
