package com.superwheel.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
