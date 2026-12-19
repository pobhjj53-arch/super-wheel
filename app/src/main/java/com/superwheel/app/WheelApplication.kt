package com.superwheel.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.ContextCompat
import com.superwheel.app.data.AppCatalog
import com.superwheel.app.data.InstalledApp
import com.superwheel.app.data.WheelConfig
import com.superwheel.app.data.WheelPreferences
import com.superwheel.app.data.activePackages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

class WheelApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferences by lazy { WheelPreferences(this) }
    private val configState = MutableStateFlow(WheelConfig())
    val config = configState.asStateFlow()
    private val pinnedState = MutableStateFlow(AppCatalog.Empty)
    val pinnedCatalog = pinnedState.asStateFlow()
    private val pickerState = MutableStateFlow(AppCatalog.Empty)
    val pickerCatalog = pickerState.asStateFlow()

    // State and cache writes stay on main, so cancelled background decodes cannot refill the cache.
    private val firstConfig = CompletableDeferred<WheelConfig>()
    private val pinnedJobs = mutableMapOf<String, Job>()
    private var pinnedPackages = emptySet<String>()
    private var pickerJob: Job? = null
    private var pickerSession: Any? = null
    private var releaseJob: Job? = null
    private var pickerRevision = 0L
    private val pickerIconLoads = Dispatchers.IO.limitedParallelism(4)

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                    intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                ) return
                val pkg = intent.data?.schemeSpecificPart ?: return
                AppCatalog.evictIcon(pkg)
                if (pkg in pinnedPackages) {
                    pinnedJobs.remove(pkg)?.cancel()
                    removePinned(pkg)
                    if (intent.action != Intent.ACTION_PACKAGE_REMOVED) loadPinned(pkg)
                }
                invalidatePicker()
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)

        scope.launch {
            while (isActive) {
                preferences.config.collect { next ->
                    updatePinnedPackages(next.activePackages())
                    configState.value = next
                    firstConfig.complete(next)
                }
                // An I/O fallback completes the flow. Re-subscribe so a recovered store can update the UI.
                delay(1000)
            }
        }
        scope.launch {
            if (!awaitConfig().slotsInitialized) {
                val defaults = AppCatalog.loadMetadata(this@WheelApplication)
                try {
                    preferences.seed(defaults.favourites.map(InstalledApp::packageName))
                } catch (error: IOException) {
                    Log.w("WheelApplication", "Could not save default slots", error)
                }
            }
        }
    }

    suspend fun awaitConfig(): WheelConfig = firstConfig.await()

    private fun updatePinnedPackages(next: Set<String>) {
        if (next == pinnedPackages) return
        val removed = pinnedPackages - next
        val added = next - pinnedPackages
        pinnedPackages = next
        for (pkg in removed) pinnedJobs.remove(pkg)?.cancel()
        val retained = pinnedState.value.installed.filter { it.packageName in next }
        if (retained.size != pinnedState.value.installed.size) pinnedState.value = AppCatalog(retained, emptyList())
        if (pickerSession == null && releaseJob == null) AppCatalog.retainIcons(next)
        for (pkg in added) loadPinned(pkg)
    }

    private fun removePinned(pkg: String) {
        val old = pinnedState.value
        if (pkg in old.byPackage) pinnedState.value = AppCatalog(old.installed.filterNot { it.packageName == pkg }, emptyList())
    }

    private fun loadPinned(pkg: String) {
        pinnedJobs[pkg] = scope.launch {
            val app = AppCatalog.loadPinned(this@WheelApplication, pkg, AppCatalog.cachedIcon(pkg))
            pinnedJobs.remove(pkg)
            if (app != null && pkg in pinnedPackages) {
                AppCatalog.cacheIcon(pkg, app.icon)
                pinnedState.value = AppCatalog(pinnedState.value.installed + app, emptyList())
            }
        }
    }

    fun openPicker() {
        if (pickerSession != null) return
        releaseJob?.cancel()
        releaseJob = null
        if (pickerState.value.isFullLoaded) pickerSession = Any() else reloadPicker()
    }

    private fun invalidatePicker() {
        if (pickerSession == null) releasePicker() else reloadPicker()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        invalidatePicker()
    }

    private fun reloadPicker() {
        pickerJob?.cancel()
        val session = Any()
        pickerSession = session
        pickerJob = scope.launch {
            val catalog = AppCatalog.loadMetadata(this@WheelApplication)
            if (pickerSession === session) pickerState.value = catalog.copy(revision = ++pickerRevision)
        }
    }

    fun closePicker() {
        if (pickerSession == null) return
        endSession()
        // Rebinding several slots in a row should only query PackageManager once.
        releaseJob = scope.launch {
            delay(20_000)
            releasePicker()
        }
    }

    private fun endSession() {
        pickerSession = null
        pickerJob?.cancel()
        pickerJob = null
    }

    fun releasePicker() {
        releaseJob?.cancel()
        releaseJob = null
        endSession()
        pickerState.value = AppCatalog.Empty
        AppCatalog.retainIcons(pinnedPackages)
        for (app in pinnedState.value.installed) AppCatalog.cacheIcon(app.packageName, app.icon)
    }

    internal suspend fun pickerIcon(app: InstalledApp): Bitmap? {
        val session = pickerSession ?: return null
        pinnedState.value.byPackage[app.packageName]?.icon?.let { return it }
        AppCatalog.cachedIcon(app.packageName)?.let { return it }
        val icon = AppCatalog.loadPickerIcon(this, app, pickerIconLoads)
        if (pickerSession !== session) return null
        AppCatalog.cacheIcon(app.packageName, icon)
        return icon
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN || (level >= TRIM_MEMORY_RUNNING_LOW && pickerSession == null)) {
            releasePicker()
        }
    }
}

val Context.wheelApp: WheelApplication
    get() = applicationContext as WheelApplication
