package com.superwheel.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.superwheel.app.data.AppCatalog
import com.superwheel.app.data.WheelConfig
import com.superwheel.app.data.WheelPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class WheelApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferences by lazy { WheelPreferences(this) }
    val config by lazy { preferences.config.stateIn(scope, SharingStarted.Eagerly, WheelConfig()) }
    private val catalogState = MutableStateFlow(AppCatalog.Empty)
    val catalog = catalogState.asStateFlow()
    private val catalogLock = Mutex()
    private val firstConfigDeferred = CompletableDeferred<WheelConfig>()
    @Volatile
    private var fullCatalogLoaded = false

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != Intent.ACTION_PACKAGE_REMOVED ||
                    !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                ) {
                    AppCatalog.evictIcon(intent.data?.schemeSpecificPart)
                    onPackagesChanged()
                }
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_EXPORTED)

        // Stage 1 (Fast path): read persisted config and load ONLY bound wheel icons (<50ms).
        scope.launch {
            val initial = preferences.readCurrent()
            if (!firstConfigDeferred.isCompleted) firstConfigDeferred.complete(initial)
            if (!initial.slotsInitialized) {
                ensureFullCatalogLocked(seedIfNeeded = true)
            } else {
                loadPinnedApps(initial.packages)
            }
        }
    }

    suspend fun awaitConfig(): WheelConfig = firstConfigDeferred.await()

    fun loadPinnedApps(packages: List<String?>) {
        scope.launch {
            catalogLock.withLock {
                val missing = packages.filterNotNull().distinct().filter { it !in catalogState.value.byPackage }
                if (missing.isEmpty() && catalogState.value.installed.isNotEmpty()) return@withLock
                val pinned = AppCatalog.loadPinned(this@WheelApplication, packages)
                catalogState.value = catalogState.value.mergePinned(pinned)
            }
        }
    }

    fun ensureFullCatalog() {
        if (fullCatalogLoaded) return
        scope.launch {
            ensureFullCatalogLocked(seedIfNeeded = false)
        }
    }

    private fun onPackagesChanged() {
        scope.launch {
            catalogLock.withLock {
                if (fullCatalogLoaded) {
                    val full = AppCatalog.loadFull(this@WheelApplication)
                    catalogState.value = full
                } else {
                    val pinned = AppCatalog.loadPinned(this@WheelApplication, config.value.packages)
                    catalogState.value = AppCatalog(pinned, emptyList(), isFullLoaded = false)
                }
            }
        }
    }

    private suspend fun ensureFullCatalogLocked(seedIfNeeded: Boolean) {
        catalogLock.withLock {
            if (fullCatalogLoaded && !seedIfNeeded) return@withLock
            val full = AppCatalog.loadFull(this@WheelApplication)
            if (seedIfNeeded) {
                preferences.seed(full.favourites.map { it.packageName })
            }
            catalogState.value = full
            fullCatalogLoaded = true
        }
    }
}

val Context.wheelApp: WheelApplication
    get() = applicationContext as WheelApplication
