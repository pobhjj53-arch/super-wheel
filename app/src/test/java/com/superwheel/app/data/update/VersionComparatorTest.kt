package com.superwheel.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {
    @Test
    fun comparesUnboundedNumericSegmentsAndKeepsNumericPrereleaseOrdering() {
        assertTrue(VersionComparator.isNewer("1.100000000000000000000.0", "1.99999999999999999999.0"))
        assertTrue(VersionComparator.isNewer("1.0.0-beta.100000000000000000000", "1.0.0-beta.99999999999999999999"))
        assertTrue(VersionComparator.isNewer("1.0.0-beta.latest", "1.0.0-beta.99999999999999999999"))
        assertTrue(VersionComparator.isNewer("1.0.0-beta.01.2", "1.0.0-beta.1.1"))
        assertEquals(0, VersionComparator.compare("01.000.0", "1.0.0"))
    }
    @Test
    fun comparesMajorMinorAndPatchWithOrWithoutVPrefix() {
        assertTrue(VersionComparator.isNewer("v1.0.1", "1.0.0"))
        assertTrue(VersionComparator.isNewer("V1.2.0", "v1.1.9"))
        assertTrue(VersionComparator.isNewer("2.0.0", "1.99.99"))
        assertTrue(VersionComparator.isNewer("v1.10.0", "1.2.9"))
    }

    @Test
    fun handlesEqualAndDowngradeVersions() {
        assertFalse(VersionComparator.isNewer("v1.0.0", "1.0.0"))
        assertFalse(VersionComparator.isNewer("1.0.0", "v1.0.0"))
        assertFalse(VersionComparator.isNewer("1.2", "1.2.0"))
        assertFalse(VersionComparator.isNewer("1.0.0", "1.0.1"))
        assertFalse(VersionComparator.isNewer("0.9.9", "1.0.0"))
    }

    @Test
    fun comparesPreReleaseAndStableVersionsPerSemver() {
        assertTrue(VersionComparator.isNewer("1.0.0", "1.0.0-beta.1"))
        assertFalse(VersionComparator.isNewer("1.0.0-beta.1", "1.0.0"))
        assertTrue(VersionComparator.isNewer("v1.0.0-beta.2", "1.0.0-beta.1"))
        assertTrue(VersionComparator.isNewer("1.0.0-rc.1", "1.0.0-beta.9"))
        assertTrue(VersionComparator.isNewer("1.0.1-alpha.1", "1.0.0"))
        assertEquals(0, VersionComparator.compare("1.0.0+build42", "v1.0.0"))
    }

    @Test
    fun rejectsInvalidVersionStringsSafely() {
        val invalid = listOf("", "   ", "v", "abc", "1.0.x", "1.2.3.4", "1.0-", "1..0")
        for (raw in invalid) {
            assertNull("Expected null for '$raw'", VersionComparator.parse(raw))
            assertFalse("Expected false for '$raw'", VersionComparator.isNewer(raw, "1.0.0"))
            assertFalse("Expected false when current is '$raw'", VersionComparator.isNewer("1.0.1", raw))
        }
    }
}
