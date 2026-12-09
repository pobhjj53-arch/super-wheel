package com.superwheel.app.wheel

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
    private var wheelView: WheelOverlayView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableTransitionAnimation()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT

        val fromAppPreview = intent.getBooleanExtra(EXTRA_IN_APP_PREVIEW, false)
        val forceWheel = fromAppPreview ||
            intent.getBooleanExtra(EXTRA_FORCE_WHEEL, false) ||
            intent.action == Intent.ACTION_VIEW

        val wheel = WheelOverlayView(this).apply {
            scrimAlphaTarget = if (fromAppPreview) 150 else 36
            onDismiss = { finishWithoutAnimation() }
            onSettings = {
                startActivity(MainActivity.intent(this@TransparentWheelActivity))
                finishWithoutAnimation()
            }
            onSector = { index ->
                val pkg = wheelApp.config.value.packages.getOrNull(index)
                val app = pkg?.let(wheelApp.catalog.value.byPackage::get)
                if (app != null && !AppLauncher.launch(this@TransparentWheelActivity, app)) {
                    Toast.makeText(this@TransparentWheelActivity, "无法打开该应用", Toast.LENGTH_SHORT).show()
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
        setContentView(wheel)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                wheel.dismissAnimated()
            }
        })

        scope.launch {
            val initial = wheelApp.awaitConfig()
            if (!forceWheel && !initial.tapOpensWheel) {
                startActivity(MainActivity.intent(this@TransparentWheelActivity))
                finishWithoutAnimation()
                return@launch
            }
            wheelApp.loadPinnedApps(initial.packages)
            wheel.playEnterAnimation()
            combine(wheelApp.config, wheelApp.catalog) { config, apps -> config to apps }
                .collect { (config, apps) ->
                    wheelApp.loadPinnedApps(config.packages)
                    wheel.bind(config, apps)
                }
        }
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
        wheelView = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_IN_APP_PREVIEW = "in_app_preview"
        private const val EXTRA_FORCE_WHEEL = "force_wheel"

        fun intent(context: Context, fromAppPreview: Boolean = false, forceWheel: Boolean = true): Intent =
            Intent(context, TransparentWheelActivity::class.java)
                .putExtra(EXTRA_IN_APP_PREVIEW, fromAppPreview)
                .putExtra(EXTRA_FORCE_WHEEL, forceWheel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
