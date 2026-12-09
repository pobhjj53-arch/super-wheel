package com.superwheel.app.wheel

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnPreDraw
import com.superwheel.app.data.AppLauncher
import com.superwheel.app.ui.MainActivity
import com.superwheel.app.wheelApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class TransparentWheelActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var rootFrame: FrameLayout? = null
    private var wheelView: WheelOverlayView? = null
    private var enterPreDraw: OneShotPreDrawListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableTransitionAnimation()
        // Some launchers keep the old v1.0 workspace shortcut after an in-place update.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            startActivity(MainActivity.intent(this))
            finishWithoutAnimation()
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT

        val wheel = WheelOverlayView(this, topAction = TopAction.SETTINGS).apply {
            drawScrim = false
            onDismiss = { finishWithoutAnimation() }
            onTopAction = {
                startActivity(MainActivity.intent(this@TransparentWheelActivity))
                finishWithoutAnimation()
            }
            onSector = { index ->
                val pkg = wheelApp.config.value.packages.getOrNull(index)
                if (pkg != null) {
                    val activity = this@TransparentWheelActivity
                    val app = wheelApp.pinnedCatalog.value.byPackage[pkg]
                    val launched = if (app != null) AppLauncher.launch(activity, app) else AppLauncher.launch(activity, pkg)
                    if (!launched) Toast.makeText(activity, AppLauncher.unavailableMessage(activity, pkg), Toast.LENGTH_SHORT).show()
                }
                finishWithoutAnimation()
            }
        }
        wheelView = wheel
        ViewCompat.setOnApplyWindowInsetsListener(wheel) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            wheel.updateSafeInsets(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val container = FrameLayout(this).apply {
            addView(wheel, FrameLayout.LayoutParams(-1, -1))
        }
        rootFrame = container
        setContentView(container)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                wheel.dismissAnimated()
            }
        })

        scope.launch {
            wheelApp.awaitConfig()
            resetPresentation(wheel)
            combine(wheelApp.config, wheelApp.pinnedCatalog) { config, apps -> config to apps }
                .collect { (config, apps) -> wheel.bind(config, apps) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            startActivity(MainActivity.intent(this))
            finishWithoutAnimation()
            return
        }
        wheelView?.let(::resetPresentation)
    }

    private fun resetPresentation(wheel: WheelOverlayView) {
        enterPreDraw?.removeListener()
        wheel.onCollapsed()
        wheel.touchEnabled = false
        val scrimAlpha = if (intent.getBooleanExtra(EXTRA_IN_APP_PREVIEW, false)) 150 else 60
        rootFrame?.setBackgroundColor(Color.argb(scrimAlpha, 10, 26, 24))
        enterPreDraw = wheel.doOnPreDraw {
            enterPreDraw = null
            wheel.playEnterAnimation()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) wheelView?.cancelTouch()
    }

    private fun finishWithoutAnimation() {
        finish()
        disableTransitionAnimation()
    }

    private fun disableTransitionAnimation() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        enterPreDraw?.removeListener()
        enterPreDraw = null
        rootFrame = null
        wheelView = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_IN_APP_PREVIEW = "in_app_preview"
        fun intent(context: Context, fromAppPreview: Boolean = false): Intent =
            Intent(context, TransparentWheelActivity::class.java)
                .putExtra(EXTRA_IN_APP_PREVIEW, fromAppPreview)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
