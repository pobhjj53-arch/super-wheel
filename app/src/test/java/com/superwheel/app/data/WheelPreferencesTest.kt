package com.superwheel.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class WheelPreferencesTest {
    @Test
    fun diskReadFailureEmitsDefaultsAndUnblocksInitialRead() = runBlocking {
        val preferences = WheelPreferences(readOnly(flow { throw IOException("disk unavailable") }))
        assertEquals(WheelConfig(), preferences.readCurrent())
    }

    @Test
    fun nonIoErrorsAreNotSwallowed() {
        val preferences = WheelPreferences(readOnly(flow { error("unexpected") }))
        assertThrows(IllegalStateException::class.java) { runBlocking { preferences.readCurrent() } }
    }

    @Test
    fun validPreferencesAreStillRead() = runBlocking {
        val preferences = WheelPreferences(readOnly(flowOf(preferencesOf(intPreferencesKey("count") to 4))))
        assertEquals(4, preferences.readCurrent().count)
    }

    @Test
    fun styleAndHapticsRoundTripThroughPreferences() = runBlocking {
        val state = MutableStateFlow(preferencesOf())
        val store = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                return transform(state.value).also { state.value = it }
            }
        }
        val preferences = WheelPreferences(store)
        assertEquals(WheelStyle.LIGHT, preferences.readCurrent().style)
        assertTrue(preferences.readCurrent().haptics)
        preferences.setStyle(WheelStyle.AUTO)
        preferences.setHaptics(false)
        val readBack = WheelPreferences(store)
        assertEquals(WheelStyle.AUTO, readBack.readCurrent().style)
        assertFalse(readBack.readCurrent().haptics)
        preferences.setHaptics(true)
        assertTrue(readBack.readCurrent().haptics)
    }

    @Test
    fun unlockingEnablesDesktopHoldAndPreservesBindings() = runBlocking {
        val state = MutableStateFlow(preferencesOf())
        val store = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(state.value).also { state.value = it }
        }
        val preferences = WheelPreferences(store)
        preferences.setSlot(0, "app")
        preferences.setEnabled(false)
        preferences.setWheelLocked(true)
        preferences.unlockDesktopWheel()
        val restored = WheelPreferences(store).readCurrent()
        assertFalse(restored.wheelLocked)
        assertTrue(restored.enabled)
        assertEquals("app", restored.packages.first())
    }

    @Test
    fun existingSavedStylesKeepTheirAppearanceAndDefaultToHapticsOn() = runBlocking {
        for (style in listOf(WheelStyle.LIGHT, WheelStyle.DARK, WheelStyle.NEON)) {
            val stored = preferencesOf(stringPreferencesKey("style") to style.name)
            val config = WheelPreferences(readOnly(flowOf(stored))).readCurrent()
            assertEquals(style, config.style)
            assertEquals(style, config.style.resolve(systemDark = true))
            assertEquals(style, config.style.resolve(systemDark = false))
            assertTrue(config.haptics)
        }
        assertEquals(WheelStyle.DARK, WheelStyle.AUTO.resolve(systemDark = true))
        assertEquals(WheelStyle.LIGHT, WheelStyle.AUTO.resolve(systemDark = false))
    }

    @Test
    fun activePackagesDropsDisabledAndReboundSlotsAndDeduplicates() {
        val original = WheelConfig(count = 6, packages = listOf("a", "b", "a", null, "c", "d", "e"))
        assertEquals(setOf("a", "b", "c", "d"), original.activePackages())
        val resized = original.copy(count = 4, packages = listOf("a", "new", "a", null, "c", "d", "e"))
        assertEquals(setOf("a", "new"), resized.activePackages())
    }

    private fun readOnly(values: Flow<Preferences>) = object : DataStore<Preferences> {
        override val data = values
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            error("Not used by read tests")
    }
}
