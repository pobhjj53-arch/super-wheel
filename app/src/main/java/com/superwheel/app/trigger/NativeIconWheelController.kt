package com.superwheel.app.trigger

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnPreDraw
import com.superwheel.app.data.AppCatalog
import com.superwheel.app.data.WheelConfig
import com.superwheel.app.trigger.NativeIconGesture.Action
import com.superwheel.app.wheel.Point
import com.superwheel.app.wheel.TopAction
import com.superwheel.app.wheel.WheelGeometry
import com.superwheel.app.wheel.WheelOverlayView

internal class NativeIconWheelController(
    private val service: AccessibilityService,
    private val verifyHome: () -> Boolean,
    private val openSettings: () -> Unit,
    private val openApp: (String) -> Unit,
    private val lockWheel: () -> Unit,
    private val onGestureFinished: () -> Unit
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val gesture = NativeIconGesture(ViewConfiguration.get(service).scaledTouchSlop)
    private var host: TouchWindow? = null
    private var wheel: WheelOverlayView? = null
    private var anchor: Rect? = null
    private var closing = false
    private var dispatchingTouch = false
    private var destroyPending = false
    private var enterPreDraw: OneShotPreDrawListener? = null
    private var expandedReady = false
    private var config = WheelConfig()
    private var catalog = AppCatalog.Empty
    private val params = WindowManager.LayoutParams(
        0, 0, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // Keep split touch off so the same window receives the second finger as ACTION_POINTER_DOWN.
        BASE_FLAGS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Super Wheel touch target"
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    val isWheelOpen get() = gesture.isWheelOpen || closing
    val hasTouchWindow get() = host != null && anchor != null

    private val hold = Runnable {
        if (gesture.isHoldingForWheel) {
            if (!verifyHome()) hideAnchor()
            else if (gesture.hold(SystemClock.uptimeMillis()) == Action.OPEN_WHEEL) expand()
        }
    }

    fun bind(config: WheelConfig, catalog: AppCatalog) {
        this.config = config
        this.catalog = catalog
        wheel?.bind(config, catalog)
    }

    fun attach(bounds: Rect): Boolean {
        if (destroyPending) return false
        if (anchor == bounds && host != null) return true
        if (isWheelOpen) return hasTouchWindow
        if (gesture.primaryPointer != null) {
            // Do not let a moving launcher icon inherit the original pointer's press.
            handler.removeCallbacks(hold)
            gesture.setAttached(false)
        }
        anchor = Rect(bounds)
        setWindowBounds(bounds)
        host?.let {
            it.visibility = View.VISIBLE
            return relayout().also(gesture::setAttached)
        }
        val next = TouchWindow(service)
        if (windowOperation { windowManager.addView(next, params) }) {
            host = next
            gesture.setAttached(true)
            return true
        }
        anchor = null
        return false
    }

    fun hideAnchor() {
        handler.removeCallbacks(hold)
        gesture.setAttached(false)
        if (anchor == null) return
        anchor = null
        collapseOverlay()
        host?.visibility = View.GONE
        val hiddenFlags = BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (params.flags != hiddenFlags) {
            params.flags = hiddenFlags
            relayout()
        }
    }

    fun destroyWindow() {
        if (dispatchingTouch) {
            if (!destroyPending) {
                destroyPending = true
                handler.post { destroyWindow() }
            }
            return
        }
        destroyPending = false
        handler.removeCallbacks(hold)
        gesture.setAttached(false)
        collapseOverlay()
        val previous = host
        host = null
        wheel = null
        anchor = null
        if (previous != null) windowOperation { windowManager.removeView(previous) }
    }

    private fun expand() {
        val container = host ?: return
        val bounds = anchor ?: return
        val overlay = wheel ?: WheelOverlayView(service, topAction = TopAction.LOCK).also { view ->
            view.drawScrim = false
            view.onDismiss = { shrink() }
            view.onTopAction = { confirmLock() }
            view.onSector = { commitSector(it) }
            ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
                val safe = insets.getInsetsIgnoringVisibility(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                view.updateSafeInsets(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
            view.visibility = View.GONE
            container.addView(view, FrameLayout.LayoutParams(-1, -1))
            wheel = view
        }
        overlay.anchorAt(Point(bounds.exactCenterX(), bounds.exactCenterY()))
        overlay.bind(config, catalog)
        overlay.onCollapsed()
        expandedReady = false
        params.x = 0
        params.y = 0
        params.width = WindowManager.LayoutParams.MATCH_PARENT
        params.height = WindowManager.LayoutParams.MATCH_PARENT
        // Changing LayoutParams keeps the original Window and input channel, including pointer 0.
        if (!relayout()) return
        container.setBackgroundColor(android.graphics.Color.argb(66, 10, 26, 24))
        overlay.visibility = View.VISIBLE
        ViewCompat.requestApplyInsets(overlay)
        enterPreDraw = overlay.doOnPreDraw {
            enterPreDraw = null
            expandedReady = true
            overlay.playEnterAnimation()
        }
    }

    private fun shrink() {
        val bounds = anchor ?: return
        collapseOverlay()
        setWindowBounds(bounds)
        relayout()
        onGestureFinished()
    }

    private fun collapseOverlay() {
        enterPreDraw?.removeListener()
        enterPreDraw = null
        expandedReady = false
        closing = false
        host?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        wheel?.let {
            it.onCollapsed()
            it.visibility = View.GONE
        }
    }

    private fun dismiss() {
        if (closing) return
        if (!expandedReady) {
            shrink()
            return
        }
        closing = true
        wheel?.dismissAnimated() ?: shrink()
    }

    private fun commitSector(index: Int) {
        if (!verifyHome()) {
            hideAnchor()
            return
        }
        val pkg = config.packages.getOrNull(index)?.takeIf { index in 0 until config.count }
        if (pkg == null) {
            dismiss()
        } else {
            hideAnchor()
            openApp(pkg)
        }
    }

    private fun confirmLock() {
        if (!verifyHome()) {
            hideAnchor()
            return
        }
        host?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        destroyWindow()
        lockWheel()
    }

    private fun setWindowBounds(bounds: Rect) {
        params.flags = BASE_FLAGS
        params.x = bounds.left
        params.y = bounds.top
        params.width = bounds.width()
        params.height = bounds.height()
    }

    private fun relayout(): Boolean {
        val current = host ?: return false
        if (windowOperation { windowManager.updateViewLayout(current, params) }) return true
        destroyWindow()
        return false
    }

    private inline fun windowOperation(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (error: RuntimeException) {
        when (error) {
            is WindowManager.BadTokenException, is WindowManager.InvalidDisplayException,
            is IllegalArgumentException, is IllegalStateException, is SecurityException -> {
                Log.w("NativeIconWheel", "Accessibility window unavailable", error)
                false
            }
            else -> throw error
        }
    }

    private fun sectorAt(start: Point, current: Point): Int? {
        if (expandedReady) return wheel?.sectorForSwipe(start, current)
        val deadZone = 24 * service.resources.displayMetrics.density
        return WheelGeometry.sectorForSwipe(start, current, config.count, deadZone)
    }

    private fun finishGesture(result: NativeIconGesture.Release) {
        when (result.action) {
            Action.OPEN_SETTINGS -> {
                val stillHome = verifyHome()
                hideAnchor()
                if (stillHome) openSettings()
            }
            Action.DISMISS -> if (result.sector != null) commitSector(result.sector) else dismiss()
            Action.LOCK -> confirmLock()
            else -> onGestureFinished()
        }
    }

    private inner class TouchWindow(context: AccessibilityService) : FrameLayout(context) {
        init {
            // No background, no drawing, and no accessibility node replacing the launcher icon.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isMotionEventSplittingEnabled = false
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (host !== this || anchor == null || destroyPending) return true
            dispatchingTouch = true
            try {
                handleTouch(event)
            } finally {
                dispatchingTouch = false
            }
            return true
        }

        private fun handleTouch(event: MotionEvent) {
            val index = event.actionIndex
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val point = event.screenPoint(index)
                    if (closing) {
                        val bounds = anchor ?: return
                        if (!bounds.contains(point.x.toInt(), point.y.toInt())) return
                        shrink()
                    }
                    if (!verifyHome()) {
                        hideAnchor()
                        return
                    }
                    handler.removeCallbacks(hold)
                    gesture.down(event.getPointerId(index), point, event.downTime, config.holdMs)
                    handler.postAtTime(hold, event.downTime + config.holdMs)
                }
                MotionEvent.ACTION_MOVE -> {
                    val pointer = gesture.primaryPointer ?: return
                    val primaryIndex = event.findPointerIndex(pointer)
                    if (primaryIndex < 0) return
                    // Check coalesced samples too, so a brief excursion cannot turn into a long press.
                    if (gesture.isHoldingForWheel) {
                        for (sample in 0 until event.historySize) {
                            val offsetX = event.rawX - event.x
                            val offsetY = event.rawY - event.y
                            val point = Point(event.getHistoricalX(primaryIndex, sample) + offsetX,
                                event.getHistoricalY(primaryIndex, sample) + offsetY)
                            gesture.move(pointer, point, ::sectorAt)
                            if (!gesture.isHoldingForWheel) break
                        }
                    }
                    val selection = gesture.move(pointer, event.screenPoint(primaryIndex), ::sectorAt)
                    if (isWheelOpen) wheel?.aim(selection, haptic = true)
                    if (!gesture.isHoldingForWheel) handler.removeCallbacks(hold)
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    val hitsLock = expandedReady && !closing && wheel?.hitTopAction(event.screenPoint(index)) == true
                    if (gesture.secondaryDown(event.getPointerId(index), hitsLock) == Action.LOCK) wheel?.aim(null)
                    if (!gesture.isHoldingForWheel) handler.removeCallbacks(hold)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    val lifted = event.getPointerId(index)
                    if (lifted == gesture.primaryPointer) handler.removeCallbacks(hold)
                    if (closing) return
                    val result = gesture.up(lifted, event.screenPoint(index), event.eventTime,
                        hasRemainingPointers = event.actionMasked == MotionEvent.ACTION_POINTER_UP, ::sectorAt)
                    if (result.action != Action.NONE || event.actionMasked == MotionEvent.ACTION_UP) finishGesture(result)
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(hold)
                    if (!closing) finishGesture(gesture.cancel())
                }
            }
        }
    }

    private fun MotionEvent.screenPoint(index: Int): Point = if (Build.VERSION.SDK_INT >= 29) {
        Point(getRawX(index), getRawY(index))
    } else {
        Point(rawX - x + getX(index), rawY - y + getY(index))
    }

    private companion object {
        const val BASE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    }
}
