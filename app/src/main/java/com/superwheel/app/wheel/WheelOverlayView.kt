package com.superwheel.app.wheel

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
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
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

class WheelOverlayView(
    context: Context,
    private val preview: Boolean = false,
    private val topAction: TopAction = TopAction.SETTINGS
) : View(context) {
    private var config = WheelConfig()
    private var slots: List<InstalledApp?> = List(config.count) { null }
    private var density = resources.displayMetrics.density
    private var touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var selected: Int? = null
    private var lift = 1f
    private var aimAnimator: ValueAnimator? = null
    private var transitionAnimator: ValueAnimator? = null
    private var revealAlpha = if (preview) 1f else 0f
    private var isClosing = false
    private var press: Point? = null
    private var primaryPointer = MotionEvent.INVALID_POINTER_ID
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
        if (screenAnchor == screenPoint) return
        screenAnchor = screenPoint
        invalidateGeometryCache()
    }

    fun hitTopAction(screenPoint: Point): Boolean {
        getLocationOnScreen(screenLocation)
        val local = Point(screenPoint.x - screenLocation[0], screenPoint.y - screenLocation[1])
        ensureGeometry()
        return cachedSettingsTarget?.hits(local) == true
    }

    fun sectorForSwipe(start: Point, current: Point, screenLeft: Float, screenRight: Float): Int? {
        ensureGeometry()
        return cachedGeometry.sectorForSwipe(start, current, config.count, density, screenLeft, screenRight)
    }

    private fun invalidateGeometryCache() {
        cachedWidth = -1
    }

    private fun ensureGeometry() {
        if (cachedWidth == width && cachedHeight == height && cachedSize == config.size) return
        cachedWidth = width
        cachedHeight = height
        cachedSize = config.size

        if (width <= 0 || height <= 0) {
            cachedGeometry = WheelGeometry(Point(0f, 0f), 0f)
            cachedSettingsTarget = null
            return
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
            val radius = WheelGeometry.reachableRadius(edge, density, config.size)
            val center = screenAnchor?.let {
                getLocationOnScreen(screenLocation)
                Point(it.x - screenLocation[0], it.y - screenLocation[1])
            } ?: Point((safe.left + safe.right) / 2f, (safe.top + safe.bottom) / 2f)
            val geometry = WheelGeometry.fitForTopAction(center, safe, radius, density)
            cachedGeometry = geometry
            cachedSettingsTarget = geometry.topActionTarget(safe, density)
        }
    }

    fun bind(config: WheelConfig, catalog: AppCatalog) {
        val newSlots = List(config.count) { config.packages.getOrNull(it)?.let(catalog.byPackage::get) }
        if (this.config == config && slots == newSlots) return
        if (slots != newSlots) renderer.bindSlots(newSlots)
        this.config = config
        slots = newSlots
        if (selected != null && selected!! >= config.count) selected = null
        accessibility.invalidateRoot()
        invalidate()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        density = resources.displayMetrics.density
        touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        renderer.updateConfiguration(density, newConfig.fontScale)
        invalidateGeometryCache()
        invalidate()
    }

    fun playEnterAnimation() {
        if (preview) return
        isClosing = false
        touchEnabled = true
        transitionAnimator?.dispose()
        transitionAnimator = null
        ensureGeometry()
        pivotX = cachedGeometry.center.x
        pivotY = cachedGeometry.center.y
        revealAlpha = 1f
        if (!ValueAnimator.areAnimatorsEnabled()) {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            invalidate()
            return
        }
        scaleX = 0.80f
        scaleY = 0.80f
        alpha = 0f
        invalidate()
        val overshoot = OvershootInterpolator(0.85f)
        transitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 185L
            addUpdateListener { anim ->
                val raw = anim.animatedFraction
                val eased = overshoot.getInterpolation(raw)
                val s = 0.80f + 0.20f * eased
                scaleX = s
                scaleY = s
                alpha = (raw * 1.45f).coerceIn(0f, 1f)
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
        cancelTouch()
        transitionAnimator?.dispose()
        transitionAnimator = null
        if (!ValueAnimator.areAnimatorsEnabled()) {
            alpha = 0f
            onDismiss()
            return
        }
        val startScale = scaleX
        val startAlpha = alpha
        transitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 110L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                val s = startScale + (0.88f - startScale) * t
                scaleX = s
                scaleY = s
                alpha = startAlpha * (1f - t)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onDismiss()
                }
            })
            start()
        }
    }

    fun aim(index: Int?, haptic: Boolean = false, animate: Boolean = true) {
        if (selected == index) return
        selected = index
        aimAnimator?.dispose()
        aimAnimator = null
        lift = 1f
        if (index != null && haptic && config.haptics) wheelTickHaptic()
        if (index != null && animate && ValueAnimator.areAnimatorsEnabled() && isShown) {
            lift = 0f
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

    private fun localHit(point: Point, bounded: Boolean): Int? {
        ensureGeometry()
        return cachedGeometry.sectorAt(point, config.count, bounded)
    }

    override fun onDraw(canvas: Canvas) {
        if (revealAlpha <= 0.005f) return
        ensureGeometry()
        val geometry = cachedGeometry
        val settingsTarget = cachedSettingsTarget

        if (drawScrim) {
            val alpha = (scrimAlphaTarget * revealAlpha).roundToInt().coerceIn(0, 255)
            canvas.drawColor(Color.argb(alpha, 12, 30, 27))
        }

        if (geometry.radius <= 0f) return

        val systemDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val style = config.style.resolve(systemDark)
        renderer.draw(canvas, geometry, style, config, slots, selected, lift, revealAlpha, topAction)

        if (!preview && settingsTarget != null) {
            renderer.drawTopActionCapsule(
                canvas,
                settingsTarget.button,
                style,
                settingsPressed,
                revealAlpha,
                topAction
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            cancelTouch()
            return true
        }
        if (!touchEnabled || isClosing) return event.actionMasked != MotionEvent.ACTION_DOWN
        ensureGeometry()
        val geometry = cachedGeometry
        val settingsTarget = cachedSettingsTarget

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val point = Point(event.x, event.y)
                primaryPointer = event.getPointerId(event.actionIndex)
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
                val index = event.findPointerIndex(primaryPointer)
                if (index < 0) return true
                val point = Point(event.getX(index), event.getY(index))
                if (pressingSettings) {
                    val nowPressed = settingsTarget?.hits(point) == true
                    if (nowPressed != settingsPressed) {
                        settingsPressed = nowPressed
                        invalidate()
                    }
                    return true
                }
                val down = press ?: return true
                if (!preview) {
                    dragged = dragged || hypot(point.x - down.x, point.y - down.y) > touchSlop
                    aim(localHit(point, !dragged), haptic = true)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) != primaryPointer) return true
                primaryPointer = MotionEvent.INVALID_POINTER_ID
                val point = Point(event.getX(index), event.getY(index))
                if (pressingSettings) {
                    val fire = settingsTarget?.hits(point) == true
                    pressingSettings = false
                    settingsPressed = false
                    invalidate()
                    if (fire) {
                        if (config.haptics) wheelConfirmHaptic()
                        performClick()
                        onTopAction()
                    }
                    return true
                }
                val down = press ?: return true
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
        }
        return true
    }

    fun cancelTouch() {
        val active = primaryPointer != MotionEvent.INVALID_POINTER_ID || settingsPressed
        primaryPointer = MotionEvent.INVALID_POINTER_ID
        press = null
        dragged = false
        pressingSettings = false
        settingsPressed = false
        if (active) {
            if (!preview) aim(null, animate = false)
            invalidate()
        }
    }

    fun onCollapsed() {
        cancelTouch()
        selected = null
        lift = 1f
        scaleX = 1f
        scaleY = 1f
        alpha = if (preview) 1f else 0f
        revealAlpha = if (preview) 1f else 0f
        isClosing = false
        touchEnabled = true
        aimAnimator?.dispose()
        transitionAnimator?.dispose()
        aimAnimator = null
        transitionAnimator = null
        invalidate()
    }

    private fun ValueAnimator.dispose() {
        removeAllUpdateListeners()
        removeAllListeners()
        cancel()
    }

    override fun performClick(): Boolean = super.performClick()

    private val accessibility = object : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val point = Point(x, y)
            ensureGeometry()
            if (!preview && cachedSettingsTarget?.hits(point) == true) return SETTINGS_VIRTUAL_ID
            return localHit(point, true) ?: INVALID_ID
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            ensureGeometry()
            if (cachedGeometry.radius > 0f) repeat(config.count) { virtualViewIds.add(it) }
            if (!preview && cachedSettingsTarget != null) virtualViewIds.add(SETTINGS_VIRTUAL_ID)
        }

        @Suppress("DEPRECATION") // ExploreByTouchHelper requires bounds in the host view.
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            ensureGeometry()
            val wheel = cachedGeometry
            val settingsTarget = cachedSettingsTarget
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
        onCollapsed()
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

private class WheelRenderer(private val context: Context, private val preview: Boolean) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val slice = Path()
    private val line = Path()
    private val outer = RectF()
    private val inner = RectF()
    private val imageRect = RectF()
    private val brand = context.getDrawable(R.drawable.ic_brand)!!.mutate()
    private val settingsIcon = context.getDrawable(R.drawable.ic_settings)!!.mutate()
    private val lockIcon = context.getDrawable(R.drawable.ic_lock)!!.mutate()
    private var density = context.resources.displayMetrics.density
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var fontScale = context.resources.configuration.fontScale.coerceIn(.9f, 1.25f)
    private var labels = List<String?>(8) { null }
    private val cache = WheelRenderCache<WheelText>()
    private var capsuleLayout: CapsuleText? = null

    init { prepareText() }

    fun bindSlots(slots: List<InstalledApp?>) {
        labels = slots.map { it?.label }
        prepareText()
    }

    fun updateConfiguration(density: Float, scale: Float) {
        this.density = density
        fontScale = scale.coerceIn(.9f, 1.25f)
        capsuleLayout = null
        prepareText()
    }

    private fun prepareText() {
        val count = labels.size
        cache.update(count, labels, fontScale) {
            val small = count > 8
            WheelText(
                slots = labels.map { it?.let { value -> prepareLabel(value, if (small) 6.1f else 7.7f, if (small) 30f else 43f) } },
                hub = labels.map { it?.let { value -> prepareLabel(value, 8.5f, 44f, strong = true) } },
                title = prepareLabel("超级轮盘", 7.2f, 39f, strong = true),
                swipe = prepareLabel("滑向应用", 6.1f, 52f),
                tapOrSwipe = prepareLabel("点选或滑向应用", 6.1f, 52f, truncate = false),
                empty = prepareLabel("未设置应用", 6.1f, 39f),
                launch = prepareLabel("松手打开", 6.1f, 39f)
            )
        }
    }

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
        val topColor = when (style) {
            WheelStyle.LIGHT, WheelStyle.AUTO -> 0xfaffffff.toInt()
            WheelStyle.DARK -> 0xf2354d4f.toInt()
            WheelStyle.NEON -> 0xf2163a44.toInt()
        }
        val bottomColor = when (style) {
            WheelStyle.LIGHT, WheelStyle.AUTO -> 0xf2d3f3ea.toInt()
            WheelStyle.DARK -> 0xea1c2e30.toInt()
            WheelStyle.NEON -> 0xea0b222a.toInt()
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
        val cy = bounds.top + corner
        val shader = ensureCapsuleShader(bounds.top, bounds.bottom, style)

        fill(tint(0x26112e26, .16f * alphaFactor))
        canvas.drawRoundRect(
            bounds.left, bounds.top + 3 * density, bounds.right, bounds.bottom + 3 * density,
            corner, corner, paint
        )
        gradient(shader, alphaFactor)
        canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, corner, corner, paint)
        if (pressed) {
            fill(tint(p.accent, .13f * alphaFactor))
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, corner, corner, paint)
        }

        val borderColor = if (style == WheelStyle.NEON) tint(p.rim, .85f * alphaFactor) else tint(p.rim, .92f * alphaFactor)
        stroke(borderColor, density)
        canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, corner, corner, paint)

        val iconSize = 15.5f * density
        val gap = 5f * density
        val inkColor = tint(p.ink, alphaFactor)
        fill(inkColor)
        paint.typeface = medium
        paint.textAlign = Paint.Align.LEFT
        val label = topAction.label
        val layout = capsuleLayout?.takeIf { it.width == bounds.width && it.label == label } ?: run {
            paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, context.resources.displayMetrics)
            val maxTextWidth = bounds.width - iconSize - gap - 16 * density
            val measured = paint.measureText(label)
            val fitted = if (maxTextWidth > 0f && measured > maxTextWidth) {
                paint.textSize *= maxTextWidth / measured
                maxTextWidth
            } else measured
            CapsuleText(label, bounds.width, paint.textSize, iconSize + gap + fitted,
                (paint.ascent() + paint.descent()) / 2).also { capsuleLayout = it }
        }
        paint.textSize = layout.size
        val left = bounds.left + (bounds.width - layout.contentWidth) / 2f
        val actionIcon = if (topAction == TopAction.LOCK) lockIcon else settingsIcon
        actionIcon.setTint(inkColor)
        actionIcon.setBounds(
            left.roundToInt(), (cy - iconSize / 2).roundToInt(),
            (left + iconSize).roundToInt(), (cy + iconSize / 2).roundToInt()
        )
        actionIcon.draw(canvas)
        canvas.drawText(label, left + iconSize + gap, cy - layout.centerOffset, paint)
    }

    fun draw(
        canvas: Canvas,
        geometry: WheelGeometry,
        style: WheelStyle,
        config: WheelConfig,
        slots: List<InstalledApp?>,
        selected: Int?,
        lift: Float,
        alphaFactor: Float,
        topAction: TopAction
    ) {
        if (geometry.radius <= 0f) return
        val p = palette(style)
        val hub = geometry.hubRatio * 100f
        ensureWheelShaders(p, style, config.opacity, hub)

        canvas.save()
        canvas.translate(geometry.center.x, geometry.center.y)
        canvas.scale(geometry.radius / 100f, geometry.radius / 100f)

        gradient(glowShader!!, alphaFactor)
        canvas.drawCircle(0f, 3f, 111f, paint)
        gradient(bodyShader!!, alphaFactor)
        canvas.drawCircle(0f, 0f, 100f, paint)
        gradient(rimShader!!, alphaFactor)
        canvas.drawCircle(0f, 0f, 100f, paint)

        val directions = cache.directions
        val labels = requireNotNull(cache.text)
        val sweep = directions.sweep
        stroke(tint(p.divider, (if (preview) .93f else .67f) * alphaFactor), if (preview) .9f else .68f)
        for (index in 0 until config.count) {
            val dx = directions.dividerX[index]
            val dy = directions.dividerY[index]
            canvas.drawLine(
                dx * hub, dy * hub, dx * 99.5f, dy * 99.5f, paint
            )
        }
        stroke(tint(p.rim, .42f * alphaFactor), .45f)
        canvas.drawCircle(0f, 0f, 98.1f, paint)
        stroke(tint(p.rim, .96f * alphaFactor), if (style == WheelStyle.NEON) 1.9f else 1.08f)
        neonRimShader?.let {
            paint.shader = it
            paint.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
        }
        canvas.drawCircle(0f, 0f, 99.5f, paint)

        if (selected != null) {
            val angle = directions.angle(selected)
            val dx = directions.centerX[selected]
            val dy = directions.centerY[selected]
            val offset = 4.0f * lift
            wedge(angle - sweep / 2 + .55f, sweep - 1.1f, hub - 2.8f)
            gradient(activeWedgeShader!!, alphaFactor)
            canvas.drawPath(slice, paint)
            for (width in ACTIVE_GLOW_WIDTHS) {
                stroke(tint(p.glow, .12f * alphaFactor), width)
                canvas.drawPath(slice, paint)
            }
            stroke(tint(if (preview) p.accent else p.rim, .94f * alphaFactor), .9f)
            canvas.drawPath(slice, paint)
            drawSlot(canvas, slots[selected], labels.slots[selected], p, dx * 72f, dy * 72f, config, alphaFactor,
                iconScale = 1f + .12f * lift, iconOffsetX = dx * offset, iconOffsetY = dy * offset)
            if (preview) {
                canvas.save()
                canvas.translate(dx * 72f + 19, dy * 72f - 6)
                pencil(canvas, p.accent)
                canvas.restore()
            }
        }
        for (index in 0 until config.count) {
            if (index != selected) {
                drawSlot(canvas, slots[index], labels.slots[index], p,
                    directions.centerX[index] * 72f, directions.centerY[index] * 72f, config, alphaFactor)
            }
        }
        drawHub(canvas, p, hub, slots.getOrNull(selected ?: -1), selected, directions, labels, config.labels, alphaFactor, topAction)
        canvas.restore()
    }

    private fun drawSlot(
        canvas: Canvas,
        app: InstalledApp?,
        label: FittedLabel?,
        p: GlassPalette,
        x: Float,
        y: Float,
        config: WheelConfig,
        alphaFactor: Float,
        iconScale: Float = 1f,
        iconOffsetX: Float = 0f,
        iconOffsetY: Float = 0f
    ) {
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
        icon(canvas, app.icon, x + iconOffsetX, iconY + iconOffsetY, size * iconScale, alphaFactor)
        if (config.labels && label != null) {
            // Leave room for the selected icon to grow toward the label.
            text(canvas, label, x, iconY + size / 2 + 6f, tint(p.ink, alphaFactor))
        }
    }

    private fun drawHub(
        canvas: Canvas,
        p: GlassPalette,
        hub: Float,
        app: InstalledApp?,
        selected: Int?,
        directions: WheelDirections,
        labels: WheelText,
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
        for (index in 0 until directions.count) {
            val dist = hub - 3.6f
            fill(tint(p.glow, (if (selected == index) 1f else .74f) * alphaFactor))
            canvas.drawCircle(directions.centerX[index] * dist, directions.centerY[index] * dist,
                if (selected == index) 2.6f else 1.9f, paint)
        }
        if (selected != null) drawArrow(canvas, p, directions.angle(selected), hub, alphaFactor)
        val ink = tint(p.ink, alphaFactor)
        text(canvas, labels.title, 0f, -33f, ink)
        if (app != null) {
            icon(canvas, app.icon, 0f, -10f, 21f, alphaFactor)
            if (showLabel && selected != null) labels.hub[selected]?.let { text(canvas, it, 0f, 2.3f, ink) }
        } else {
            brand.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
            brand.setBounds(-11, -21, 11, 1)
            brand.draw(canvas)
        }
        val hint = when {
            selected == null && topAction == TopAction.LOCK -> labels.swipe
            selected == null -> labels.tapOrSwipe
            app == null -> labels.empty
            else -> labels.launch
        }
        fill(tint(p.middle, .96f * alphaFactor))
        val half = if (selected == null) 28f else 21.5f
        canvas.drawRoundRect(-half, 16.2f, half, 30.2f, 7f, 7f, paint)
        text(canvas, hint, 0f, 19f, ink)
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

    private fun prepareLabel(
        label: String, size: Float, maxWidth: Float, strong: Boolean = false, truncate: Boolean = true
    ): FittedLabel {
        val typeface = if (strong) bold else medium
        paint.typeface = typeface
        paint.textSize = size * fontScale
        val display = if (truncate) fitWheelLabel(label, maxWidth, paint::measureText) else label
        return FittedLabel(display, typeface, paint.textSize, -paint.ascent())
    }

    private fun text(canvas: Canvas, label: FittedLabel, x: Float, top: Float, color: Int) {
        fill(color)
        paint.typeface = label.typeface
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = label.size
        canvas.drawText(label.display, x, top + label.baseline, paint)
    }

    private fun palette(style: WheelStyle) = when (style) {
        WheelStyle.LIGHT, WheelStyle.AUTO -> lightGlass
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

    private data class FittedLabel(val display: String, val typeface: Typeface, val size: Float, val baseline: Float)
    private data class CapsuleText(
        val label: String, val width: Float, val size: Float, val contentWidth: Float, val centerOffset: Float
    )
    private data class WheelText(
        val slots: List<FittedLabel?>, val hub: List<FittedLabel?>, val title: FittedLabel, val swipe: FittedLabel,
        val tapOrSwipe: FittedLabel, val empty: FittedLabel, val launch: FittedLabel
    )

    companion object {
        private val ACTIVE_GLOW_WIDTHS = floatArrayOf(5.6f, 3.5f, 2f)
    }
}
