package com.superwheel.app.trigger

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.TextView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.superwheel.app.R
import com.superwheel.app.data.AppLauncher
import com.superwheel.app.data.WheelConfig
import com.superwheel.app.ui.MainActivity
import com.superwheel.app.wheelApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.math.roundToInt

data class AnchorStatus(
    val serviceConnected: Boolean = false,
    val onHome: Boolean = false,
    val iconFound: Boolean = false,
    val locked: Boolean = false
)

class WheelAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private var scope: CoroutineScope? = null
    private var controller: NativeIconWheelController? = null
    private var config: WheelConfig? = null
    private var homePackage: String? = null
    private var lockPending = false
    private var scrollSettlesAt = 0L
    private var launchSettlesAt = 0L
    private val homeSettle = HomeSettleDebounce()
    private var syncAt = Long.MAX_VALUE
    private var receiverRegistered = false
    private var screenInteractive = false
    private val appName by lazy { getString(R.string.app_name) }

    // Probe before the trailing debounce, then recheck as Launcher finishes animating.
    private val recovery = listOf(40L, 90L, 150L, 220L, 340L, 600L, 1100L).map { delay ->
        delay to Runnable {
            if (screenInteractive && trackingAllowed()) syncAnchor(refresh = true)
        }
    }
    private var recoveringUntil = 0L

    private var lockNotice: TextView? = null
    private val removeNotice = Runnable {
        lockNotice?.let { getSystemService(WindowManager::class.java).removeView(it) }
        lockNotice = null
    }

    private val sync = Runnable {
        syncAt = Long.MAX_VALUE
        homeSettle.reset()
        syncAnchor()
    }

    private val trackingReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    dismissNotice()
                    screenInteractive = false
                    cancelSync()
                    scrollSettlesAt = 0L
                    launchSettlesAt = 0L
                    controller?.destroyWindow()
                    publish(onHome = false, iconFound = false)
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    if (intent.action == Intent.ACTION_SCREEN_ON) {
                        screenInteractive = true
                        homePackage = defaultHome()
                    }
                    if (screenInteractive && trackingAllowed()) scheduleHomeSync()
                }
                Intent.ACTION_PACKAGE_CHANGED, Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED -> {
                    val previous = homePackage
                    homePackage = defaultHome()
                    if (previous != homePackage && screenInteractive && trackingAllowed()) {
                        clearAnchor(onHome = false)
                        scheduleHomeSync()
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        stopTracking()
        super.onServiceConnected()
        val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = serviceScope
        controller = NativeIconWheelController(
            this, verifyHome = { trackingAllowed() && isVerifiedHome() },
            openSettings = ::launchSettings, openApp = ::launchApp, lockWheel = ::lock,
            onGestureFinished = { scheduleSync(0) }
        )
        mutableStatus.value = AnchorStatus(serviceConnected = true)
        homePackage = defaultHome()
        screenInteractive = power.isInteractive
        ContextCompat.registerReceiver(this, trackingReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        ContextCompat.registerReceiver(this, trackingReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        serviceScope.launch {
            wheelApp.awaitConfig()
            wheelApp.config.collect { next ->
                val trackingChanged = config?.enabled != next.enabled || config?.wheelLocked != next.wheelLocked
                config = next
                if (next.wheelLocked) lockPending = false
                controller?.bind(next, wheelApp.pinnedCatalog.value)
                if (!next.wheelLocked) dismissNotice()
                if (trackingChanged) syncNow()
            }
        }
        serviceScope.launch {
            wheelApp.pinnedCatalog.collect { apps -> config?.let { controller?.bind(it, apps) } }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val overlay = controller ?: return
        if (!screenInteractive || !trackingAllowed()) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (overlay.ownsAccessibilityWindow(event.windowId)) return
                if (homePackage == null) homePackage = defaultHome()
                val pkg = event.packageName?.toString()
                if (pkg != null && pkg != homePackage && !isVerifiedHome()) {
                    launchSettlesAt = 0L
                    cancelSync()
                    clearAnchor(onHome = false)
                    scheduleSync()
                    return
                }
                if (overlay.hasTouchWindow && !isVerifiedHome()) clearAnchor(onHome = false)
                scheduleHomeSync()
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                if (Build.VERSION.SDK_INT >= 28) {
                    val changes = event.windowChanges
                    if (changes != 0 && changes and OWN_OVERLAY_PROPERTIES == changes &&
                        overlay.ownsAccessibilityWindow(event.windowId)
                    ) return
                }
                if (overlay.hasTouchWindow && !isVerifiedHome()) clearAnchor(onHome = false)
                scheduleHomeSync()
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (homePackage == null || event.packageName?.toString() != homePackage || overlay.isWheelOpen) return
                // Launcher3 also reports a scroll as the workspace animates back into focus.
                if (SystemClock.uptimeMillis() < recoveringUntil && isVerifiedHome()) {
                    syncAnchor(refresh = true)
                    return
                }
                scrollSettlesAt = SystemClock.uptimeMillis() + SCROLL_SETTLE_MS
                clearAnchor(onHome = mutableStatus.value.onHome)
                postSyncAt(maxOf(scrollSettlesAt, launchSettlesAt, homeSettle.dueAt))
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (homePackage != null && event.packageName?.toString() == homePackage && !overlay.isWheelOpen &&
                    affectsIcon(event.contentChangeTypes) && SystemClock.uptimeMillis() >= scrollSettlesAt
                ) {
                    if (!overlay.hasTouchWindow) scheduleHomeSync() else scheduleSync()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.hideAnchor()
        if (scope != null) {
            homePackage = defaultHome()
            syncNow()
        }
    }

    override fun onInterrupt() {
        cancelSync()
        clearAnchor(onHome = false)
        // An interruption stops current feedback, but does not disable desktop gestures.
        if (screenInteractive && trackingAllowed()) scheduleHomeSync()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopTracking()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopTracking()
        super.onDestroy()
    }

    private fun stopTracking() {
        dismissNotice()
        cancelSync()
        scope?.cancel()
        scope = null
        controller?.destroyWindow()
        controller = null
        config = null
        homePackage = null
        lockPending = false
        scrollSettlesAt = 0L
        launchSettlesAt = 0L
        screenInteractive = false
        if (receiverRegistered) unregisterReceiver(trackingReceiver)
        receiverRegistered = false
        mutableStatus.value = AnchorStatus()
    }

    private fun scheduleSync(delayMs: Long = 48L) {
        val at = maxOf(SystemClock.uptimeMillis() + delayMs, scrollSettlesAt, launchSettlesAt, homeSettle.dueAt)
        if (at < syncAt) postSyncAt(at)
    }

    private fun scheduleRecovery() {
        recoveringUntil = SystemClock.uptimeMillis() + recovery.last().first
        recovery.forEach { (delay, check) -> handler.postDelayed(check, delay) }
    }

    private fun scheduleHomeSync() {
        val now = SystemClock.uptimeMillis()
        if (controller?.hasTouchWindow == false) {
            if (now >= recoveringUntil) scheduleRecovery()
            // Never debounce the first verified HOME frame behind a previous app's events.
            syncAnchor(refresh = true)
        }
        homeSettle.onTransition(now)
        postSyncAt(maxOf(homeSettle.dueAt, scrollSettlesAt, launchSettlesAt))
    }

    private fun postSyncAt(at: Long) {
        if (at == syncAt) return
        handler.removeCallbacks(sync)
        syncAt = at
        handler.postAtTime(sync, at)
    }

    private fun cancelSync() {
        recovery.forEach { handler.removeCallbacks(it.second) }
        recoveringUntil = 0L
        handler.removeCallbacks(sync)
        syncAt = Long.MAX_VALUE
        homeSettle.reset()
    }

    private fun syncNow() {
        cancelSync()
        if (screenInteractive && trackingAllowed()) scheduleHomeSync() else syncAnchor()
    }

    private fun syncAnchor(refresh: Boolean = false) {
        val overlay = controller ?: return
        if (!screenInteractive || !trackingAllowed()) {
            overlay.destroyWindow()
            publish(onHome = screenInteractive && mutableStatus.value.onHome, iconFound = false)
            return
        }
        val waitMs = maxOf(scrollSettlesAt, launchSettlesAt) - SystemClock.uptimeMillis()
        if (waitMs > 0L) {
            scheduleSync(waitMs)
            return
        }
        if (homePackage == null) homePackage = defaultHome()
        val root = verifiedHomeRoot()
        try {
            if (root == null) {
                clearAnchor(onHome = false)
                return
            }
            if (overlay.isWheelOpen) return
            val screen = screenBounds()
            if (refresh) root.refresh()
            val bounds = findIconBounds(root, screen)
            val attached = bounds != null && overlay.attach(bounds, screen)
            if (attached) {
                publish(onHome = true, iconFound = true)
            } else {
                clearAnchor(onHome = true)
                // The launcher may repopulate its tree without another content event.
                if (!refresh && SystemClock.uptimeMillis() >= recoveringUntil) scheduleRecovery()
            }
        } finally {
            root?.release()
        }
    }

    private fun trackingAllowed(): Boolean = config?.let { it.enabled && !it.wheelLocked && !lockPending } == true

    private fun clearAnchor(onHome: Boolean) {
        controller?.hideAnchor()
        publish(onHome, iconFound = false)
    }

    private fun affectsIcon(changeTypes: Int): Boolean =
        changeTypes == AccessibilityEvent.CONTENT_CHANGE_TYPE_UNDEFINED || changeTypes and (
            AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE or AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT or
                AccessibilityEvent.CONTENT_CHANGE_TYPE_CONTENT_DESCRIPTION
            ) != 0

    private fun publish(onHome: Boolean, iconFound: Boolean) {
        mutableStatus.value = AnchorStatus(scope != null, onHome, iconFound, config?.wheelLocked == true || lockPending)
    }

    private fun defaultHome(): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        return packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeUnless { it == "android" }
    }

    private fun isVerifiedHome(): Boolean {
        val root = verifiedHomeRoot() ?: return false
        root.release()
        return true
    }

    private fun verifiedHomeRoot(): AccessibilityNodeInfo? {
        val home = homePackage ?: return null
        if (!power.isInteractive || keyguard.isKeyguardLocked) return null
        val windowList = windows
        var active: AccessibilityNodeInfo? = null
        var returnedRoot: AccessibilityNodeInfo? = null
        try {
            // A closing app can remain above Launcher until the exit animation ends.
            val apps = windowList.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            val app = apps.firstOrNull { it.isFocused } ?: apps.maxByOrNull { it.layer } ?: return null
            // Status/navigation bars are non-focused. The notification shade, system dialogs and IME are not.
            if (windowList.any { window ->
                    window.layer > app.layer && (
                        window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                            (window.type == AccessibilityWindowInfo.TYPE_SYSTEM && (window.isFocused || window.isActive))
                        )
                }) return null

            active = rootInActiveWindow
            val activeId = active?.windowId
            val fromOwnOverlay = controller?.hasTouchWindow == true && active?.packageName?.toString() == packageName &&
                windowList.any { it.id == activeId && it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            // Focus may switch before the active accessibility root on a fast return.
            val root = when {
                activeId == app.id -> active ?: return null
                fromOwnOverlay || app.isFocused -> app.root ?: return null
                else -> return null
            }
            if (root.packageName?.toString() == home) {
                returnedRoot = root
                return root
            }
            if (root !== active) root.release()
            return null
        } finally {
            if (returnedRoot !== active) active?.release()
            if (Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                windowList.forEach(AccessibilityWindowInfo::recycle)
            }
        }
    }

    private fun screenBounds(): Rect =
        if (Build.VERSION.SDK_INT >= 30) {
            getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        } else {
            @Suppress("DEPRECATION")
            android.graphics.Point().let {
                getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(it)
                Rect(0, 0, it.x, it.y)
            }
        }

    private fun findIconBounds(root: AccessibilityNodeInfo, screen: Rect): IconTarget? {
        val density = resources.displayMetrics.density
        val minPx = (32 * density).roundToInt()
        val matches = root.findAccessibilityNodeInfosByText(appName)
        try {
            for (node in matches) {
                if (node.packageName?.toString() != homePackage || !node.isVisibleToUser || !node.isClickable) continue
                if (node.text?.toString() != appName && node.contentDescription?.toString() != appName) continue
                if (hasExcludedAncestor(node)) continue
                val hit = Rect()
                node.getBoundsInScreen(hit)
                if (!screen.contains(hit) || hit.width() < minPx || hit.height() < minPx) continue
                return iconTarget(hit.left, hit.top, hit.width(), hit.height(), density, !node.text.isNullOrEmpty())
            }
        } finally {
            matches.forEach { it.release() }
        }
        return null
    }

    private fun hasExcludedAncestor(node: AccessibilityNodeInfo): Boolean {
        var parent: AccessibilityNodeInfo? = null
        var view = node
        try {
            repeat(16) {
                val id = view.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()
                if (EXCLUDED_IDS.any(id::contains)) return true
                val next = view.parent ?: return false
                parent?.release()
                view = next
                parent = next
            }
        } finally {
            parent?.release()
        }
        return false
    }

    private fun lock() {
        val serviceScope = scope ?: return
        lockPending = true
        cancelSync()
        publish(onHome = true, iconFound = false)
        serviceScope.launch {
            try {
                wheelApp.preferences.setWheelLocked(true)
                showLockNotice()
            } catch (error: IOException) {
                Log.w("WheelAccessibility", "Could not save lock", error)
                lockPending = false
                syncNow()
                Toast.makeText(this@WheelAccessibilityService, R.string.wheel_lock_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun dismissNotice() {
        handler.removeCallbacks(removeNotice)
        removeNotice.run()
    }

    private fun showLockNotice() {
        if (!screenInteractive || keyguard.isKeyguardLocked) return
        dismissNotice()
        val dp = resources.displayMetrics.density
        val notice = TextView(this).apply {
            setText(R.string.lock_confirmation)
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding((22 * dp).toInt(), (12 * dp).toInt(), (22 * dp).toInt(), (12 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 28 * dp
                setColor(0xF0066559.toInt())
            }
            elevation = 6 * dp
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (84 * dp).roundToInt()
            title = "Super Wheel lock confirmation"
        }
        try {
            getSystemService(WindowManager::class.java).addView(notice, params)
            lockNotice = notice
            handler.postDelayed(removeNotice, 1800L)
        } catch (error: WindowManager.BadTokenException) {
            Toast.makeText(this, R.string.wheel_locked_notice, Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchSettings() {
        prepareForLaunch()
        startActivity(MainActivity.intent(this))
    }

    private fun launchApp(packageName: String) {
        prepareForLaunch()
        val app = wheelApp.pinnedCatalog.value.byPackage[packageName]
        val launched = if (app != null) AppLauncher.launch(this, app) else AppLauncher.launch(this, packageName)
        if (!launched) {
            Toast.makeText(this, AppLauncher.unavailableMessage(this, packageName), Toast.LENGTH_SHORT).show()
            launchSettlesAt = 0L
            syncNow()
        }
    }

    private fun prepareForLaunch() {
        launchSettlesAt = SystemClock.uptimeMillis() + 350L
        publish(onHome = true, iconFound = false)
        scheduleSync(350L)
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.release() {
        if (Build.VERSION.SDK_INT < 33) recycle()
    }

    companion object {
        private const val SCROLL_SETTLE_MS = 84L
        private const val OWN_OVERLAY_PROPERTIES = AccessibilityEvent.WINDOWS_CHANGE_TITLE or
            AccessibilityEvent.WINDOWS_CHANGE_BOUNDS or AccessibilityEvent.WINDOWS_CHANGE_LAYER or
            AccessibilityEvent.WINDOWS_CHANGE_PARENT or AccessibilityEvent.WINDOWS_CHANGE_CHILDREN
        private val EXCLUDED_IDS = listOf(
            "all_apps", "allapps", "apps_list", "apps_view", "drawer", "search_results", "search_container",
            "recents", "overview", "task_view", "task_thumbnail", "deep_shortcuts"
        )
        private val mutableStatus = MutableStateFlow(AnchorStatus())
        val status = mutableStatus.asStateFlow()
    }
}
