package com.superwheel.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class WheelStyle(val title: String) {
    LIGHT("浅色液态玻璃"), DARK("深色磨砂玻璃"), NEON("霓虹微光"), AUTO("跟随系统");

    internal fun resolve(systemDark: Boolean): WheelStyle =
        if (this == AUTO) (if (systemDark) DARK else LIGHT) else this
}

val slotCounts = listOf(4, 6, 8, 10, 12)
val holdDurations = listOf(140, 180, 300)

data class WheelConfig(
    val count: Int = 8,
    val style: WheelStyle = WheelStyle.LIGHT,
    val opacity: Int = 65,
    val size: Int = 80,
    val labels: Boolean = true,
    val enabled: Boolean = true,
    val wheelLocked: Boolean = false,
    val holdMs: Int = 180,
    val slotsInitialized: Boolean = false,
    val packages: List<String?> = List(12) { null },
    val haptics: Boolean = true
)

internal fun WheelConfig.activePackages(): Set<String> = packages.take(count).filterNotNull().toSet()

private val Context.wheelStore by preferencesDataStore("wheel_preferences")

class WheelPreferences internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.wheelStore)
    private val slotKeys = List(12) { stringPreferencesKey("slot_$it") }
    private val initialized = booleanPreferencesKey("slots_initialized")
    private val count = intPreferencesKey("count")
    private val style = stringPreferencesKey("style")
    private val opacity = intPreferencesKey("opacity")
    private val size = intPreferencesKey("size")
    private val labels = booleanPreferencesKey("labels")
    private val enabled = booleanPreferencesKey("desktop_wheel_enabled")
    private val wheelLocked = booleanPreferencesKey("wheel_locked")
    private val holdMs = intPreferencesKey("hold_ms")
    private val haptics = booleanPreferencesKey("haptics")

    val config = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { p ->
        val defaults = WheelConfig()
        defaults.copy(
            count = p[count]?.takeIf(slotCounts::contains) ?: defaults.count,
            style = WheelStyle.entries.firstOrNull { it.name == p[style] } ?: defaults.style,
            opacity = (p[opacity] ?: defaults.opacity).coerceIn(30, 95),
            size = (p[size] ?: defaults.size).coerceIn(60, 100),
            labels = p[labels] ?: defaults.labels,
            haptics = p[haptics] ?: defaults.haptics,
            enabled = p[enabled] ?: defaults.enabled,
            wheelLocked = p[wheelLocked] ?: defaults.wheelLocked,
            holdMs = p[holdMs]?.takeIf(holdDurations::contains) ?: defaults.holdMs,
            slotsInitialized = p[initialized] == true,
            packages = slotKeys.map { p[it] }
        )
    }

    suspend fun readCurrent(): WheelConfig = config.first()

    suspend fun seed(packages: List<String>) {
        if (packages.isEmpty()) return
        store.edit { p ->
            if (p[initialized] != true) {
                packages.take(8).forEachIndexed { index, pkg -> p[slotKeys[index]] = pkg }
                p[initialized] = true
            }
        }
    }

    suspend fun setSlot(index: Int, pkg: String?) {
        store.edit { p ->
            val key = slotKeys[index]
            if (pkg == null) p.remove(key) else p[key] = pkg
            p[initialized] = true
        }
    }

    suspend fun setCount(value: Int) = set(count, value)
    suspend fun setStyle(value: WheelStyle) = set(style, value.name)
    suspend fun setOpacity(value: Int) = set(opacity, value)
    suspend fun setSize(value: Int) = set(size, value)
    suspend fun setLabels(value: Boolean) = set(labels, value)
    suspend fun setHaptics(value: Boolean) = set(haptics, value)
    suspend fun setEnabled(value: Boolean) = set(enabled, value)
    suspend fun unlockDesktopWheel() {
        store.edit {
            it[wheelLocked] = false
            it[enabled] = true
        }
    }

    suspend fun setWheelLocked(value: Boolean) = set(wheelLocked, value)
    suspend fun setHoldMs(value: Int) = set(holdMs, value)

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }
}
