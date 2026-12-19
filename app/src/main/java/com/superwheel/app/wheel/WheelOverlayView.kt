package com.superwheel.app.wheel

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityManager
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
import android.view.animation.PathInterpolator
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
    private var boundCatalog: AppCatalog? = null
    private var transition: ValueAnimator? = null
    private var startScale = 1f
    private var startAlpha = 1f
    private val lowRam = context.getSystemService(ActivityManager::class.java).isLowRamDevice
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

    fun showLockPending() {
        aim(null)
        settingsPressed = true
        invalidate()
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
                .32f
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
            val geometry = screenAnchor?.let {
                // The full-screen host stays unscaled while the wheel animates around its pivot.
                rootView.getLocationOnScreen(screenLocation)
                val origin = Point(it.x - screenLocation[0], it.y - screenLocation[1])
                WheelGeometry.atTouch(origin, safe, radius, density)
            } ?: WheelGeometry.fitForTopAction(
                Point((safe.left + safe.right) / 2f, (safe.top + safe.bottom) / 2f), safe, radius, density
            )
            cachedGeometry = geometry
            cachedSettingsTarget = geometry.topActionTarget(safe, density)
        }
    }

    fun bind(config: WheelConfig, catalog: AppCatalog) {
        val rebind = this.config.count != config.count || this.config.packages != config.packages ||
            boundCatalog !== catalog
        if (!rebind && this.config == config) return
        if (rebind) {
            boundCatalog = catalog
            val next = List(config.count) { config.packages.getOrNull(it)?.let(catalog.byPackage::get) }
            if (slots != next) {
                slots = next
                renderer.bindSlots(next)
                if ((selected ?: -1) >= config.count) aim(null, animate = false)
                accessibility.invalidateRoot()
            }
        }
        this.config = config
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
        transition?.cancel()
        ensureGeometry()
        pivotX = cachedGeometry.center.x
        pivotY = cachedGeometry.center.y
        alpha = 1f
        if (!ValueAnimator.areAnimatorsEnabled()) {
            scaleX = 1f
            scaleY = 1f
            revealAlpha = 1f
            invalidate()
            return
        }
        scaleX = .86f
        scaleY = .86f
        // On a high-refresh screen the text would otherwise be rasterized at many
        // intermediate sizes. Bound the temporary RGBA layer to 12 MiB and release
        // it as soon as the wheel closes. Larger / low-memory screens fade paint.
        if (isHardwareAccelerated && !lowRam && width.toLong() * height <= MAX_LAYER_PIXELS) {
            setLayerType(LAYER_TYPE_HARDWARE, null)
            alpha = 0f
            revealAlpha = 1f
        } else {
            revealAlpha = 0f
        }
        invalidate()
        runTransition()
    }

    fun dismissAnimated() {
        if (preview) {
            onDismiss()
            return
        }
        if (isClosing) return
        transition?.cancel()
        isClosing = true
        touchEnabled = false
        cancelTouch()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            alpha = 0f
            onDismiss()
            return
        }
        runTransition()
    }

    private fun runTransition() {
        startScale = scaleX
        startAlpha = if (layerType == LAYER_TYPE_HARDWARE) alpha else revealAlpha
        val animator = transition ?: ValueAnimator.ofFloat(0f, 1f).apply {
            addUpdateListener {
                val t = it.animatedFraction
                val endScale = if (isClosing) .89f else 1f
                val scale = startScale + (endScale - startScale) * t
                scaleX = scale
                scaleY = scale
                val opacity = if (isClosing) {
                    startAlpha * ((1f - t) / .64f).coerceAtMost(1f)
                } else {
                    (t * 1.65f).coerceAtMost(1f)
                }
                if (layerType == LAYER_TYPE_HARDWARE) {
                    alpha = opacity
                } else if (revealAlpha != opacity) {
                    revealAlpha = opacity
                    invalidate()
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (isClosing) onDismiss()
                }
            })
            transition = this
        }
        animator.interpolator = if (isClosing) CLOSE_CURVE else OPEN_CURVE
        animator.duration = if (isClosing) 105L else 175L
        animator.start()
    }

    fun aim(index: Int?, haptic: Boolean = false, animate: Boolean = true) {
        if (selected == index) return
        val previous = selected
        selected = index
        if (preview && isAttachedToWindow) {
            previous?.let { accessibility.invalidateVirtualView(it) }
            index?.let { accessibility.invalidateVirtualView(it) }
        }
        aimAnimator?.cancel()
        lift = 1f
        if (index != null && haptic && config.haptics) wheelTickHaptic()
        if (index != null && animate && ValueAnimator.areAnimatorsEnabled() && isShown) {
            lift = 0f
            val animator = aimAnimator ?: ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 145L
                interpolator = OvershootInterpolator(1.1f)
                addUpdateListener {
                    lift = it.animatedFraction
                    invalidate()
                }
                aimAnimator = this
            }
            animator.start()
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
        isClosing = false
        transition?.cancel()
        if (layerType != LAYER_TYPE_NONE) setLayerType(LAYER_TYPE_NONE, null)
        cancelTouch()
        selected = null
        lift = 1f
        scaleX = 1f
        scaleY = 1f
        alpha = if (preview) 1f else 0f
        revealAlpha = if (preview) 1f else 0f
        touchEnabled = true
        aimAnimator?.cancel()
        invalidate()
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
        private const val MAX_LAYER_PIXELS = 3L * 1024 * 1024
        private val OPEN_CURVE = PathInterpolator(.16f, .86f, .24f, 1f)
        private val CLOSE_CURVE = PathInterpolator(.4f, 0f, .68f, .43f)
    }
}

private val lightGlass = GlassPalette(
    0xfff8ffff.toInt(), 0xffb9deed.toInt(), 0xffe6fffa.toInt(), 0xffffffff.toInt(),
    0xffeffefa.toInt(), 0xff102837.toInt(), 0xff13b7b0.toInt(), 0xff006978.toInt(),
    0xff006875.toInt(), 0xff51afc6.toInt()
)
private val darkGlass = GlassPalette(
    0xff557171.toInt(), 0xff172426.toInt(), 0xff476568.toInt(), 0xffd2eef0.toInt(),
    0xffbed7d8.toInt(), 0xfff1faf8.toInt(), 0xff389887.toInt(), 0xff135c53.toInt(),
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
    private var sliceIndex = -1
    private var sliceSweep = 0f
    private var sliceHub = 0f
    private val outer = RectF()
    private val inner = RectF()
    private val imageRect = RectF()
    private val brand by lazy(LazyThreadSafetyMode.NONE) { context.getDrawable(R.drawable.ic_brand)!!.mutate() }
    private val settingsIcon by lazy(LazyThreadSafetyMode.NONE) { context.getDrawable(R.drawable.ic_settings)!!.mutate() }
    private val lockIcon by lazy(LazyThreadSafetyMode.NONE) { context.getDrawable(R.drawable.ic_lock)!!.mutate() }
    private var density = context.resources.displayMetrics.density
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var fontScale = context.resources.configuration.fontScale.coerceIn(.9f, 1.25f)
    private var labels = List<String?>(8) { null }
    private val cache = WheelRenderCache<WheelText>()
    private var capsuleLayout: CapsuleText? = null
    private var capsuleTint = Color.TRANSPARENT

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
                slots = labels.map { it?.let { value -> prepareLabel(value, if (small) 6.5f else 7.9f, if (small) 29f else 40f) } },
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

    private fun ensureWheelShaders(p: GlassPalette, style: WheelStyle, hub: Float) {
        if (shaderStyle == style && shaderHub == hub && glowShader != null) {
            return
        }
        shaderStyle = style
        shaderHub = hub

        glowShader = RadialGradient(
            0f, 3f, 111f,
            intArrayOf(Color.TRANSPARENT, tint(p.glow, if (preview) .26f else .38f), Color.TRANSPARENT),
            floatArrayOf(.76f, .89f, 1f),
            Shader.TileMode.CLAMP
        )
        bodyShader = LinearGradient(
            -65f, -99f, 57f, 99f,
            intArrayOf(p.top, tint(p.middle, .72f), tint(p.bottom, .58f), tint(p.middle, .86f), p.top),
            floatArrayOf(0f, .26f, .54f, .82f, 1f),
            Shader.TileMode.CLAMP
        )
        rimShader = RadialGradient(
            0f, 0f, 100f,
            intArrayOf(Color.TRANSPARENT, tint(p.accent, .075f), tint(p.rim, .21f), tint(p.rim, .84f)),
            floatArrayOf(.78f, .93f, .975f, 1f),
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
            intArrayOf(p.top, tint(p.bottom, .94f), tint(p.middle, .88f), p.top),
            floatArrayOf(0f, .45f, .74f, 1f), Shader.TileMode.CLAMP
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
            WheelStyle.LIGHT, WheelStyle.AUTO -> 0xe6d9f3fa.toInt()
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
            fill(tint(p.accent, (if (topAction == TopAction.LOCK) .35f else .13f) * alphaFactor))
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
        val label = if (pressed && topAction == TopAction.LOCK) "松手锁定" else topAction.label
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
        if (capsuleTint != p.ink) {
            actionIcon.setTint(p.ink)
            capsuleTint = p.ink
        }
        actionIcon.alpha = Color.alpha(inkColor)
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
        ensureWheelShaders(p, style, hub)

        canvas.save()
        canvas.translate(geometry.center.x, geometry.center.y)
        canvas.scale(geometry.radius / 100f, geometry.radius / 100f)

        gradient(glowShader!!, alphaFactor)
        canvas.drawCircle(0f, 3f, 111f, paint)
        // Keep translucent previews legible when the wheel and the page use opposite themes.
        if (preview) {
            val darkPage = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            if (darkPage == (style == WheelStyle.LIGHT)) {
                fill(tint(if (darkPage) 0xffe1f1ee.toInt() else 0xff10252a.toInt(), .68f))
                canvas.drawCircle(0f, 0f, 100f, paint)
            }
        }
        gradient(bodyShader!!, alphaFactor * config.opacity * .0105f)
        canvas.drawCircle(0f, 0f, 100f, paint)
        gradient(rimShader!!, alphaFactor)
        canvas.drawCircle(0f, 0f, 100f, paint)

        val directions = cache.directions
        val labels = requireNotNull(cache.text)
        val sweep = directions.sweep
        stroke(tint(p.divider, (if (preview) .14f else .63f) * alphaFactor), if (preview) .68f else .55f)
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
            val dx = directions.centerX[selected]
            val dy = directions.centerY[selected]
            if (sliceIndex != selected || sliceSweep != sweep || sliceHub != hub) {
                sliceIndex = selected
                sliceSweep = sweep
                sliceHub = hub
                wedge(directions.angle(selected) - sweep / 2 + .5f, sweep - 1f, hub + .3f)
            }
            if (preview) fill(tint(p.rim, .4f))
            else gradient(activeWedgeShader!!, alphaFactor * (.72f + .28f * lift))
            canvas.drawPath(slice, paint)
            stroke(tint(p.rim, (if (preview) .36f else .94f) * alphaFactor), .84f)
            canvas.drawPath(slice, paint)
            drawSlot(canvas, slots[selected], labels.slots[selected], p, dx * 72f, dy * 72f,
                config, alphaFactor, selected = true, iconScale = 1f + .12f * lift,
                iconOffsetX = dx * 2f * lift, iconOffsetY = dy * 2f * lift)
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
        selected: Boolean = false,
        iconScale: Float = 1f,
        iconOffsetX: Float = 0f,
        iconOffsetY: Float = 0f
    ) {
        val size = when (config.count) {
            12 -> 17f
            10 -> 19.5f
            else -> 24f
        }
        if (preview && selected) {
            stroke(if (p === lightGlass) 0xff285de0.toInt() else p.rim, 1.5f)
            canvas.drawCircle(x + iconOffsetX, y + iconOffsetY - if (config.labels) 5.3f else 0f,
                size * iconScale * .56f, paint)
        }
        if (app == null) {
            fill(tint(p.rim, (if (selected) .18f else .44f) * alphaFactor))
            canvas.drawCircle(x, y, size * .43f, paint)
            stroke(tint(if (selected) Color.WHITE else p.accent, alphaFactor), 1.2f)
            canvas.drawLine(x - 3.7f, y, x + 3.7f, y, paint)
            canvas.drawLine(x, y - 3.7f, x, y + 3.7f, paint)
            return
        }
        val iconY = if (config.labels) y - 5.3f else y
        icon(canvas, app.icon, x + iconOffsetX, iconY + iconOffsetY, size * iconScale, alphaFactor)
        if (config.labels && label != null) {
            // Leave room for the selected icon to grow toward the label.
            val top = iconY + size / 2 + 3.8f
            if (!preview && !selected) {
                val half = label.halfWidth + 2.4f
                fill(tint(p.top, (if (p === lightGlass) .76f else .9f) * alphaFactor))
                canvas.drawRoundRect(x - half, top - 1f, x + half, top + label.size + 2.6f, 3f, 3f, paint)
            }
            text(canvas, label, x, top, tint(if (selected && !preview) Color.WHITE else p.ink, alphaFactor))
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
        if (selected != null) {
            val dx = directions.centerX[selected]
            val dy = directions.centerY[selected]
            fill(tint(p.accent, alphaFactor))
            canvas.drawCircle(dx * (hub - 3.5f), dy * (hub - 3.5f), 1.7f, paint)
        }
        val ink = tint(p.ink, alphaFactor)
        if (app != null) {
            icon(canvas, app.icon, 0f, if (showLabel) -13f else -8f, 23f, alphaFactor)
            if (showLabel && selected != null) labels.hub[selected]?.let { text(canvas, it, 0f, 1.6f, ink) }
        } else {
            brand.alpha = (255 * alphaFactor).roundToInt().coerceIn(0, 255)
            brand.setBounds(-11, -25, 11, -3)
            brand.draw(canvas)
            text(canvas, labels.title, 0f, 1f, ink)
        }
        val hint = when {
            selected == null && topAction == TopAction.LOCK -> labels.swipe
            selected == null -> labels.tapOrSwipe
            app == null -> labels.empty
            else -> labels.launch
        }
        fill(tint(p.middle, .68f * alphaFactor))
        val half = if (selected == null) 28f else 21.5f
        canvas.drawRoundRect(-half, 16.2f, half, 30.2f, 7f, 7f, paint)
        text(canvas, hint, 0f, 19f, ink)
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
        return FittedLabel(display, typeface, paint.textSize, -paint.ascent(), paint.measureText(display) / 2f)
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

    private data class FittedLabel(val display: String, val typeface: Typeface, val size: Float, val baseline: Float, val halfWidth: Float)
    private data class CapsuleText(
        val label: String, val width: Float, val size: Float, val contentWidth: Float, val centerOffset: Float
    )
    private data class WheelText(
        val slots: List<FittedLabel?>, val hub: List<FittedLabel?>, val title: FittedLabel, val swipe: FittedLabel,
        val tapOrSwipe: FittedLabel, val empty: FittedLabel, val launch: FittedLabel
    )

    companion object {
        private val SLOT_NUMBERS = Array(12) { (it + 1).toString().padStart(2, '0') }
    }
}
