package com.superwheel.app.wheel

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.superwheel.app.R
import com.superwheel.app.data.AppCatalog
import com.superwheel.app.data.InstalledApp
import com.superwheel.app.data.WheelConfig
import com.superwheel.app.data.WheelStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class WheelOverlayView(
    context: Context,
    private val preview: Boolean = false,
    private val topAction: TopAction = TopAction.SETTINGS
) : View(context) {
    private var config = WheelConfig()
    private var slots: List<InstalledApp?> = List(12) { null }
    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var selected: Int? = null
    private var lift = 1f
    private var aimAnimator: ValueAnimator? = null
    private var transitionAnimator: ValueAnimator? = null
    private var revealScale = 1f
    private var revealAlpha = if (preview) 1f else 0f
    private var isClosing = false
    private var press: Point? = null
    private var dragged = false
    private var pressingSettings = false
    private var settingsPressed = false

    private var safeLeft = 0
    private var safeTop = 0
    private var safeRight = 0
    private var safeBottom = 0
    private var cachedWidth = -1
    private var cachedHeight = -1
    private var cachedSize = -1
    private var cachedSafeHash = 0
    private var cachedGeometry = WheelGeometry(Point(0f, 0f), 0f)
    private var cachedSettingsTarget: WheelCapsuleTarget? = null
    private var screenAnchor: Point? = null
    private val screenLocation = IntArray(2)

    private val renderer = WheelRenderer(context, preview)

    var touchEnabled = true
    var drawScrim = !preview
    var scrimAlphaTarget = 36
    var onSector: (Int) -> Unit = {}
    var onDismiss: () -> Unit = {}
    var onTopAction: () -> Unit = {}

    init {
        isFocusable = true
    }

    fun updateSafeInsets(left: Int, top: Int, right: Int, bottom: Int) {
        if (safeLeft == left && safeTop == top && safeRight == right && safeBottom == bottom) return
        safeLeft = left
        safeTop = top
        safeRight = right
        safeBottom = bottom
        invalidateGeometryCache()
        invalidate()
    }

    fun anchorAt(screenPoint: Point) {
        screenAnchor = screenPoint
        invalidateGeometryCache()
    }

    fun hitTopAction(screenPoint: Point): Boolean {
        getLocationOnScreen(screenLocation)
        val local = Point(screenPoint.x - screenLocation[0], screenPoint.y - screenLocation[1])
        return ensureGeometry().second?.hits(local) == true
    }

    fun sectorForSwipe(start: Point, current: Point): Int? =
        ensureGeometry().first.sectorForSwipe(start, current, config.count, 24 * density)

    private fun invalidateGeometryCache() {
        cachedWidth = -1
    }

    private fun ensureGeometry(): Pair<WheelGeometry, WheelCapsuleTarget?> {
        val safeHash = ((safeLeft * 31 + safeTop) * 31 + safeRight) * 31 + safeBottom
        if (cachedWidth == width && cachedHeight == height && cachedSize == config.size && cachedSafeHash == safeHash) {
            return cachedGeometry to cachedSettingsTarget
        }
        cachedWidth = width
        cachedHeight = height
        cachedSize = config.size
        cachedSafeHash = safeHash

        if (width <= 0 || height <= 0) {
            cachedGeometry = WheelGeometry(Point(0f, 0f), 0f)
            cachedSettingsTarget = null
            return cachedGeometry to cachedSettingsTarget
        }

        if (preview) {
            val edge = min(width, height) / 2f
            val radius = edge - 9 * density
            val center = Point(width / 2f, height / 2f)
            cachedGeometry = WheelGeometry.fitWithGlow(
                center,
                Bounds(0f, 0f, width.toFloat(), height.toFloat()),
                radius,
                9 * density,
                .205f
            )
            cachedSettingsTarget = null
        } else {
            val safe = Bounds(
                safeLeft.toFloat(),
                safeTop.toFloat(),
                (width - safeRight).toFloat().coerceAtLeast(safeLeft.toFloat()),
                (height - safeBottom).toFloat().coerceAtLeast(safeTop.toFloat())
            )
            val edge = min(safe.width, safe.height) / 2f
            val radius = edge * config.size / 100f
            val center = screenAnchor?.let {
                getLocationOnScreen(screenLocation)
                Point(it.x - screenLocation[0], it.y - screenLocation[1])
            } ?: Point((safe.left + safe.right) / 2f, (safe.top + safe.bottom) / 2f)
            val geometry = WheelGeometry.fitForTopAction(center, safe, radius, density)
            cachedGeometry = geometry
            cachedSettingsTarget = geometry.topActionTarget(safe, density)
        }
        return cachedGeometry to cachedSettingsTarget
    }

    fun bind(config: WheelConfig, catalog: AppCatalog) {
        val newSlots = config.packages.map { it?.let(catalog.byPackage::get) }
        if (this.config == config && slots == newSlots) return
        this.config = config
        slots = newSlots
        if (selected != null && selected!! >= config.count) selected = null
        accessibility.invalidateRoot()
        invalidate()
    }

    fun playEnterAnimation() {
        if (preview) return
        isClosing = false
        touchEnabled = true
        transitionAnimator?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            revealScale = 1f
            revealAlpha = 1f
            invalidate()
            return
        }
        val overshoot = OvershootInterpolator(0.9f)
        transitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 190L
            addUpdateListener { anim ->
                val raw = anim.animatedFraction
                val eased = overshoot.getInterpolation(raw)
                revealScale = 0.78f + 0.22f * eased
                revealAlpha = (raw * 1.4f).coerceIn(0f, 1f)
                invalidate()
            }
            start()
        }
    }

    fun dismissAnimated() {
        if (preview) {
            onDismiss()
            return
        }
        if (isClosing) return
        isClosing = true
        touchEnabled = false
        pressingSettings = false
        settingsPressed = false
        transitionAnimator?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            revealAlpha = 0f
            onDismiss()
            return
        }
        val startScale = revealScale
        val startAlpha = revealAlpha
        transitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 110L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                revealScale = startScale + (0.88f - startScale) * t
                revealAlpha = startAlpha * (1f - t)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) onDismiss()
                }
            })
            start()
        }
    }

    fun aim(index: Int?, haptic: Boolean = false, animate: Boolean = true) {
        if (selected == index) return
        selected = index
        aimAnimator?.cancel()
        lift = 1f
        if (index != null && haptic) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (index != null && animate && ValueAnimator.areAnimatorsEnabled() && isShown) {
            aimAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 180L
                interpolator = OvershootInterpolator(.85f)
                addUpdateListener {
                    lift = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    private fun localHit(point: Point, bounded: Boolean): Int? =
        ensureGeometry().first.sectorAt(point, config.count, bounded)

    override fun onDraw(canvas: Canvas) {
        val (geometry, settingsTarget) = ensureGeometry()
        if (revealAlpha <= 0.005f) return

        if (drawScrim) {
            val alpha = (scrimAlphaTarget * revealAlpha).roundToInt().coerceIn(0, 255)
            canvas.drawColor(Color.argb(alpha, 12, 30, 27))
        }

        if (geometry.radius <= 0f) return

        canvas.save()
        if (revealScale != 1f) {
            canvas.scale(revealScale, revealScale, geometry.center.x, geometry.center.y)
        }
        renderer.draw(canvas, geometry, config, slots, selected, lift, revealAlpha, topAction)
        canvas.restore()

        if (!preview && settingsTarget != null) {
            renderer.drawTopActionCapsule(
                canvas,
                settingsTarget.button,
                config.style,
                settingsPressed,
                revealAlpha,
                topAction
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!touchEnabled || isClosing) return false
        val point = Point(event.x, event.y)
        val (geometry, settingsTarget) = ensureGeometry()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!preview && settingsTarget != null && settingsTarget.hits(point)) {
                    pressingSettings = true
                    settingsPressed = true
                    invalidate()
                    return true
                }
                pressingSettings = false
                settingsPressed = false
                press = point
                dragged = false
                if (!preview) aim(localHit(point, true), haptic = false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pressingSettings) {
                    val nowPressed = settingsTarget?.hits(point) == true
                    if (nowPressed != settingsPressed) {
                        settingsPressed = nowPressed
                        invalidate()
                    }
                    return true
                }
                val down = press ?: return false
                if (!preview) {
                    dragged = dragged || hypot(point.x - down.x, point.y - down.y) > touchSlop
                    aim(localHit(point, !dragged), haptic = true)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (pressingSettings) {
                    val fire = settingsTarget?.hits(point) == true
                    pressingSettings = false
                    settingsPressed = false
                    invalidate()
                    if (fire) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        performClick()
                        onTopAction()
                    }
                    return true
                }
                val down = press ?: return false
                dragged = dragged || hypot(point.x - down.x, point.y - down.y) > touchSlop
                press = null
                if (preview && dragged) return true
                val sector = localHit(point, true)
                    ?: if (!preview && dragged && geometry.contains(down)) {
                        localHit(point, false)
                    } else null
                performClick()
                if (sector != null) onSector(sector)
                else if (!preview) dismissAnimated()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (pressingSettings) {
                    pressingSettings = false
                    settingsPressed = false
                    invalidate()
                }
                press = null
                if (!preview) aim(null)
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private val accessibility = object : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val point = Point(x, y)
            val (_, settingsTarget) = ensureGeometry()
            if (!preview && settingsTarget?.hits(point) == true) return SETTINGS_VIRTUAL_ID
            return localHit(point, true) ?: INVALID_ID
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            val (geometry, settingsTarget) = ensureGeometry()
            if (geometry.radius > 0f) repeat(config.count) { virtualViewIds.add(it) }
            if (!preview && settingsTarget != null) virtualViewIds.add(SETTINGS_VIRTUAL_ID)
        }

        @Suppress("DEPRECATION") // ExploreByTouchHelper requires bounds in the host view.
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val (wheel, settingsTarget) = ensureGeometry()
            if (id == SETTINGS_VIRTUAL_ID && settingsTarget != null) {
                val b = settingsTarget.hitArea
                node.setBoundsInParent(Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
                node.contentDescription = topAction.description
                node.className = "android.widget.Button"
                node.isClickable = true
                node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
                return
            }
            val target = wheel.pointAt(id, config.count, wheel.radius * .72f)
            val half = min(24 * density, wheel.radius * .19f)
            node.setBoundsInParent(
                Rect(
                    (target.x - half).toInt(),
                    (target.y - half).toInt(),
                    (target.x + half).toInt(),
                    (target.y + half).toInt()
                )
            )
            node.contentDescription = "第 " + (id + 1) + " 格，" + (slots.getOrNull(id)?.label ?: "空槽位")
            node.className = "android.widget.Button"
            node.isSelected = selected == id
            node.isClickable = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, arguments: Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            if (id == SETTINGS_VIRTUAL_ID && !preview) {
                onTopAction()
                return true
            }
            if (id !in 0 until config.count) return false
            onSector(id)
            return true
        }

        override fun onVirtualViewKeyboardFocusChanged(virtualViewId: Int, hasFocus: Boolean) {
            if (hasFocus && virtualViewId in 0 until config.count) aim(virtualViewId, animate = false)
        }
    }

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibility)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        accessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        accessibility.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)

    override fun onDetachedFromWindow() {
        aimAnimator?.cancel()
        transitionAnimator?.cancel()
        aimAnimator = null
        transitionAnimator = null
        super.onDetachedFromWindow()
    }

    companion object {
        private const val SETTINGS_VIRTUAL_ID = 1000
    }
}

private val lightGlass = GlassPalette(
    0xffe8fffa.toInt(), 0xffb5dcd8.toInt(), 0xffd8fff1.toInt(), 0xfff3fffe.toInt(),
    0xffeffefa.toInt(), 0xff15322f.toInt(), 0xffd3fff6.toInt(), 0xff60eac5.toInt(),
    0xff007965.toInt(), 0xff9cffe3.toInt()
)
private val darkGlass = GlassPalette(
    0xff557171.toInt(), 0xff172426.toInt(), 0xff476568.toInt(), 0xffd2eef0.toInt(),
    0xffbed7d8.toInt(), 0xfff1faf8.toInt(), 0xff507d77.toInt(), 0xff26534e.toInt(),
    0xffb7f7e7.toInt(), 0xffadf7e2.toInt()
)
private val neonGlass = GlassPalette(
    0xff163943.toInt(), 0xff091922.toInt(), 0xff133e38.toInt(), 0xff46edff.toInt(),
    0xff8cdce8.toInt(), 0xfff2fffc.toInt(), 0xff246579.toInt(), 0xff14604d.toInt(),
    0xff96ffe3.toInt(), 0xff70ffc0.toInt()
)

private data class GlassPalette(
    val top: Int, val middle: Int, val bottom: Int, val rim: Int, val divider: Int, val ink: Int,
    val activeTop: Int, val activeBottom: Int, val accent: Int, val glow: Int
)

private class WheelRenderer(context: Context, private val preview: Boolean) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val slice = Path()
    private val line = Path()
    private val outer = RectF()
    private val inner = RectF()
    private val imageRect = RectF()
    private val brand = context.getDrawable(R.drawable.ic_brand)!!.mutate()
    private val settingsIcon = context.getDrawable(R.drawable.ic_settings)!!.mutate()
    private val lockIcon = context.getDrawable(R.drawable.ic_lock)!!.mutate()
    private val density = context.resources.displayMetrics.density
    private val capsuleTextSize = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, 13f, context.resources.displayMetrics
    )
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val fontScale = context.resources.configuration.fontScale.coerceIn(.9f, 1.25f)

    // Cached wheel shaders (normalized -100..100 coordinates; independent of pixel radius)
    private var shaderStyle: WheelStyle? = null
    private var shaderOpacity: Int = -1
    private var shaderHub: Float = -1f
    private var glowShader: RadialGradient? = null
    private var bodyShader: LinearGradient? = null
    private var rimShader: RadialGradient? = null
    private var neonRimShader: LinearGradient? = null
    private var activeWedgeShader: LinearGradient? = null
    private var hubShadowShader: RadialGradient? = null
    private var hubBodyShader: LinearGradient? = null

    // Cached settings capsule shader
    private var capsuleTop = Float.NaN
    private var capsuleBottom = Float.NaN
    private var capsuleStyle: WheelStyle? = null
    private var capsuleShader: LinearGradient? = null

    private fun ensureWheelShaders(p: GlassPalette, style: WheelStyle, opacityInt: Int, hub: Float) {
        if (shaderStyle == style && shaderOpacity == opacityInt && shaderHub == hub && glowShader != null) {
            return
        }
        shaderStyle = style
        shaderOpacity = opacityInt
        shaderHub = hub
        val opacity = opacityInt / 100f

        glowShader = RadialGradient(
            0f, 3f, 111f,
            intArrayOf(Color.TRANSPARENT, tint(p.glow, if (preview) .31f else .48f), Color.TRANSPARENT),
            floatArrayOf(.76f, .89f, 1f),
            Shader.TileMode.CLAMP
        )
        bodyShader = LinearGradient(
            -65f, -99f, 57f, 99f,
            intArrayOf(tint(p.top, opacity * 1.08f), tint(p.middle, opacity * .93f), tint(p.bottom, opacity)),
            floatArrayOf(0f, .46f, 1f),
            Shader.TileMode.CLAMP
        )
        rimShader = RadialGradient(
            0f, 0f, 100f,
            intArrayOf(Color.TRANSPARENT, tint(p.rim, .05f), tint(p.rim, .56f)),
            floatArrayOf(.73f, .94f, 1f),
            Shader.TileMode.CLAMP
        )
        neonRimShader = if (style == WheelStyle.NEON) {
            LinearGradient(-100f, -50f, 100f, 50f, p.rim, p.glow, Shader.TileMode.CLAMP)
        } else null
        activeWedgeShader = LinearGradient(
            -22f, -85f, 27f, 96f,
            tint(p.activeTop, .94f), tint(p.activeBottom, .89f),
            Shader.TileMode.CLAMP
        )
        hubShadowShader = RadialGradient(
            0f, 2f, hub + 5f,
            intArrayOf(tint(p.accent, .30f), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        hubBodyShader = LinearGradient(
            -hub, -hub, hub, hub,
            tint(p.top, .76f + opacity * .24f),
            tint(p.bottom, .63f + opacity * .25f),
            Shader.TileMode.CLAMP
        )
    }

    private fun ensureCapsuleShader(top: Float, bottom: Float, style: WheelStyle): LinearGradient {
        val current = capsuleShader
        if (current != null && capsuleTop == top && capsuleBottom == bottom && capsuleStyle == style) {
            return current
        }
        capsuleTop = top
        capsuleBottom = bottom
        capsuleStyle = style
        val (topColor, bottomColor) = when (style) {
            WheelStyle.LIGHT -> 0xf6ffffff.toInt() to 0xe6d3f3ea.toInt()
            WheelStyle.DARK -> 0xe6354d4f.toInt() to 0xd91c2e30.toInt()
            WheelStyle.NEON -> 0xe6163a44.toInt() to 0xd90b222a.toInt()
        }
        return LinearGradient(0f, top, 0f, bottom, topColor, bottomColor, Shader.TileMode.CLAMP)
            .also { capsuleShader = it }
    }

    fun drawTopActionCapsule(
        canvas: Canvas,
        bounds: Bounds,
        style: WheelStyle,
        pressed: Boolean,
        alphaFactor: Float,
        topAction: TopAction
    ) {
        val p = palette(style)
        val corner = bounds.height / 2
        val cx = (bounds.left + bounds.right) / 2f
        val cy = bounds.top + corner
        val shader = ensureCapsuleShader(bounds.top, bounds.bottom, style)

        canvas.save()
        if (pressed) canvas.scale(0.94f, 0.94f, cx, cy)

        fill(tint(0x26112e26, .16f * alphaFactor))
        canvas.drawRoundRect(
            bounds.left, bounds.top + 3 * density, bounds.right, bounds.bottom + 3 * density,
            corner, corner, paint
        )
        gradient(shader, alphaFactor)
        canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, corner, corner, paint)

        val borderColor = if (style == WheelStyle.NEON) tint(p.rim, .85f * alphaFactor) else tint(p.rim, .92f * alphaFactor)
        stroke(borderColor, density)
        canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, corner, corner, paint)

        val iconSize = 15.5f * density
        val gap = 5f * density
        val label = topAction.label
        val inkColor = tint(p.ink, alphaFactor)
        fill(inkColor)
        paint.typeface = medium
        paint.textSize = capsuleTextSize
        paint.textAlign = Paint.Align.LEFT
        val maxTextWidth = bounds.width - iconSize - gap - 16 * density
        val measured = paint.measureText(label)
        if (measured > maxTextWidth && maxTextWidth > 0f) {
            paint.textSize *= maxTextWidth / measured
        }
        val contentWidth = iconSize + gap + paint.measureText(label)
        val left = bounds.left + (bounds.width - contentWidth) / 2f
        val actionIcon = if (topAction == TopAction.LOCK) lockIcon else settingsIcon
        actionIcon.setTint(inkColor)
        actionIcon.setBounds(
            left.roundToInt(), (cy - iconSize / 2).roundToInt(),
            (left + iconSize).roundToInt(), (cy + iconSize / 2).roundToInt()
        )
        actionIcon.draw(canvas)
        canvas.drawText(label, left + iconSize + gap, cy - (paint.ascent() + paint.descent()) / 2, paint)
        canvas.restore()
    }

    fun draw(
        canvas: Canvas,
        geometry: WheelGeometry,
        config: WheelConfig,
        slots: List<InstalledApp?>,
        selected: Int?,
        lift: Float,
        alphaFactor: Float,
        topAction: TopAction
    ) {
        if (geometry.radius <= 0f) return
        val p = palette(config.style)
        val hub = geometry.hubRatio * 100f
        ensureWheelShaders(p, config.style, config.opacity, hub)

        canvas.save()
        canvas.translate(geometry.center.x, geometry.center.y)
        canvas.scale(geometry.radius / 100f, geometry.radius / 100f)

        gradient(glowShader!!, alphaFactor)
        canvas.drawCircle(0f, 3f, 111f, paint)
        gradient(bodyShader!!, alphaFactor)
        canvas.drawCircle(0f, 0f, 100f, paint)
        gradient(rimShader!!, alphaFactor)
        canvas.drawCircle(0f, 0f, 100f, paint)

        val sweep = 360f / config.count
        stroke(tint(p.divider, (if (preview) .93f else .67f) * alphaFactor), if (preview) .9f else .68f)
        for (index in 0 until config.count) {
            val boundary = radians(index * sweep - 90f - sweep / 2)
            canvas.drawLine(
                cos(boundary) * hub, sin(boundary) * hub,
                cos(boundary) * 99.5f, sin(boundary) * 99.5f, paint
            )
        }
        stroke(tint(p.rim, .42f * alphaFactor), .45f)
        canvas.drawCircle(0f, 0f, 98.1f, paint)
        stroke(tint(p.rim, .96f * alphaFactor), if (config.style == WheelStyle.NEON) 1.9f else 1.08f)
        neonRimShader?.let {
            paint.shader = it
            paint.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
        }
        canvas.drawCircle(0f, 0f, 99.5f, paint)

        if (selected != null) {
            val angle = selected * sweep - 90f
            val radians = radians(angle)
            val offset = 3.4f * lift
            canvas.save()
            canvas.translate(cos(radians) * offset, sin(radians) * offset)
            val scale = 1 + .008f * lift
            canvas.scale(scale, scale)
            wedge(angle - sweep / 2 + .55f, sweep - 1.1f, hub - 2.8f)
            gradient(activeWedgeShader!!, alphaFactor)
            canvas.drawPath(slice, paint)
            for (width in ACTIVE_GLOW_WIDTHS) {
                stroke(tint(p.glow, .12f * alphaFactor), width)
                canvas.drawPath(slice, paint)
            }
            stroke(tint(if (preview) p.accent else p.rim, .94f * alphaFactor), .9f)
            canvas.drawPath(slice, paint)
            drawSlot(canvas, slots.getOrNull(selected), p, radians, config, alphaFactor)
            if (preview) {
                canvas.save()
                canvas.translate(cos(radians) * 72f + 19, sin(radians) * 72f - 6)
                pencil(canvas, p.accent)
                canvas.restore()
            }
            canvas.restore()
        }
        for (index in 0 until config.count) {
            if (index != selected) {
                drawSlot(canvas, slots.getOrNull(index), p, radians(index * sweep - 90f), config, alphaFactor)
            }
        }
        drawHub(canvas, p, hub, slots.getOrNull(selected ?: -1), selected, config.count, config.labels, alphaFactor, topAction)
        canvas.restore()
    }

    private fun drawSlot(
        canvas: Canvas,
        app: InstalledApp?,
        p: GlassPalette,
        angle: Float,
        config: WheelConfig,
        alphaFactor: Float
    ) {
        val x = cos(angle) * 72f
        val y = sin(angle) * 72f
        val size = when (config.count) {
            12 -> 17f
            10 -> 19.5f
            else -> 24f
        }
        if (app == null) {
            fill(tint(p.rim, .44f * alphaFactor))
            canvas.drawCircle(x, y, size * .43f, paint)
            stroke(tint(p.accent, .85f * alphaFactor), 1.2f)
            canvas.drawLine(x - 3.7f, y, x + 3.7f, y, paint)
            canvas.drawLine(x, y - 3.7f, x, y + 3.7f, paint)
            return
        }
        val iconY = if (config.labels) y - 3.3f else y
        icon(canvas, app.icon, x, iconY, size, alphaFactor)
        if (config.labels) {
            text(
                canvas, app.label, x, iconY + size / 2 + 2.9f,
                if (config.count > 8) 6.1f else 7.7f, tint(p.ink, alphaFactor),
                maxWidth = if (config.count > 8) 30f else 43f
            )
        }
    }

    private fun drawHub(
        canvas: Canvas,
        p: GlassPalette,
        hub: Float,
        app: InstalledApp?,
        selected: Int?,
        count: Int,
        showLabel: Boolean,
        alphaFactor: Float,
        topAction: TopAction
    ) {
        gradient(hubShadowShader!!, alphaFactor)
        canvas.drawCircle(0f, 2f, hub + 5f, paint)
        gradient(hubBodyShader!!, alphaFactor)
        canvas.drawCircle(0f, 0f, hub, paint)
        stroke(tint(p.rim, .95f * alphaFactor), .94f)
        canvas.drawCircle(0f, 0f, hub - .3f, paint)
        if (preview) return
        for (index in 0 until count) {
            val angle = radians(index * 360f / count - 90f)
            val dist = hub - 3.6f
            fill(tint(p.glow, (if (selected == index) 1f else .74f) * alphaFactor))
            canvas.drawCircle(cos(angle) * dist, sin(angle) * dist, if (selected == index) 2.6f else 1.9f, paint)
        }
        if (selected != null) drawArrow(canvas, p, selected * 360f / count - 90f, hub, alphaFactor)
        val ink = tint(p.ink, alphaFactor)
        text(canvas, "超级轮盘", 0f, -33f, 7.2f, ink, true, maxWidth = 39f)
        if (app != null) {
            icon(canvas, app.icon, 0f, -10f, 21f, alphaFactor)
            if (showLabel) text(canvas, app.label, 0f, 2.3f, 8.5f, ink, true, maxWidth = 44f)
        } else {
            brand.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
            brand.setBounds(-11, -21, 11, 1)
            brand.draw(canvas)
        }
        val hint = when {
            selected == null && topAction == TopAction.LOCK -> "滑向应用"
            selected == null -> "点选或滑向应用"
            app == null -> "未设置应用"
            else -> "松手打开"
        }
        fill(tint(p.rim, .30f * alphaFactor))
        val half = if (selected == null) 28f else 21.5f
        canvas.drawRoundRect(-half, 16.2f, half, 30.2f, 7f, 7f, paint)
        text(canvas, hint, 0f, 19f, 6.1f, ink, maxWidth = half * 2 - 4)
    }

    private fun drawArrow(canvas: Canvas, p: GlassPalette, angle: Float, hub: Float, alphaFactor: Float) {
        canvas.save()
        canvas.rotate(angle)
        stroke(tint(p.glow, .23f * alphaFactor), 3f)
        canvas.drawLine(0f, 0f, hub + 14, 0f, paint)
        stroke(tint(p.rim, .99f * alphaFactor), .78f)
        canvas.drawLine(0f, 0f, hub + 14, 0f, paint)
        fill(tint(p.rim, alphaFactor))
        line.rewind()
        line.moveTo(hub + 16, 0f)
        line.lineTo(hub + 10, -2.8f)
        line.lineTo(hub + 10, 2.8f)
        line.close()
        canvas.drawPath(line, paint)
        fill(tint(p.glow, alphaFactor))
        canvas.drawCircle(0f, 0f, 1.75f, paint)
        canvas.restore()
    }

    private fun pencil(canvas: Canvas, color: Int) {
        canvas.save()
        canvas.rotate(43f)
        fill(color)
        canvas.drawRoundRect(-1.6f, -5f, 1.6f, 2.6f, .65f, .65f, paint)
        line.rewind()
        line.moveTo(-1.6f, 3.25f)
        line.lineTo(1.6f, 3.25f)
        line.lineTo(0f, 5.65f)
        line.close()
        canvas.drawPath(line, paint)
        canvas.restore()
    }

    private fun wedge(start: Float, sweep: Float, hub: Float) {
        outer.set(-100f, -100f, 100f, 100f)
        inner.set(-hub, -hub, hub, hub)
        slice.rewind()
        slice.arcTo(outer, start, sweep, true)
        slice.arcTo(inner, start + sweep, -sweep, false)
        slice.close()
    }

    private fun icon(canvas: Canvas, bitmap: Bitmap?, x: Float, y: Float, size: Float, alphaFactor: Float) {
        if (bitmap == null || bitmap.isRecycled) {
            brand.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
            brand.setBounds(
                (x - size / 2).roundToInt(), (y - size / 2).roundToInt(),
                (x + size / 2).roundToInt(), (y + size / 2).roundToInt()
            )
            brand.draw(canvas)
            return
        }
        val half = size / 2
        imageRect.set(x - half, y - half, x + half, y + half)
        fill(Color.WHITE)
        paint.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
        canvas.drawBitmap(bitmap, null, imageRect, paint)
        paint.alpha = 255
    }

    private fun text(
        canvas: Canvas,
        text: String,
        x: Float,
        top: Float,
        size: Float,
        color: Int,
        strong: Boolean = false,
        maxWidth: Float
    ) {
        fill(color)
        paint.typeface = if (strong) bold else medium
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = size * fontScale
        val count = text.codePointCount(0, text.length)
        var length = text.offsetByCodePoints(0, count.coerceAtMost(5))
        var display = if (length == text.length || text == "点选或滑向应用") text else text.substring(0, length) + "…"
        while (paint.measureText(display) > maxWidth && length > 0 && display != "点选或滑向应用") {
            length = text.offsetByCodePoints(length, -1)
            display = text.substring(0, length) + "…"
        }
        canvas.drawText(display, x, top - paint.ascent(), paint)
    }

    private fun palette(style: WheelStyle) = when (style) {
        WheelStyle.LIGHT -> lightGlass
        WheelStyle.DARK -> darkGlass
        WheelStyle.NEON -> neonGlass
    }

    private fun fill(color: Int) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = color
    }

    private fun stroke(color: Int, width: Float) {
        fill(color)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
    }

    private fun gradient(shader: Shader, alphaFactor: Float) {
        fill(Color.WHITE)
        paint.shader = shader
        paint.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
    }

    private fun tint(color: Int, alpha: Float) =
        (color and 0x00ffffff) or ((255 * alpha.coerceIn(0f, 1f)).roundToInt() shl 24)

    private fun radians(degrees: Float) = (degrees * PI / 180).toFloat()

    companion object {
        private val ACTIVE_GLOW_WIDTHS = floatArrayOf(5.6f, 3.5f, 2f)
    }
}
