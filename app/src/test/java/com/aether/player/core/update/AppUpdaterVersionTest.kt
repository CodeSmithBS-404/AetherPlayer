package com.aether.player.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterVersionTest {

    @Test
    fun compareSemanticVersions_handlesMultiDigitAndPrefix() {
        assertTrue(AppUpdater.compareSemanticVersions("2.8.1", "2.2.9") > 0)
        assertTrue(AppUpdater.compareSemanticVersions("v2.10.0", "2.8.9") > 0)
        assertTrue(AppUpdater.compareSemanticVersions("2.8.0", "2.8") == 0)
        assertEquals(0, AppUpdater.compareSemanticVersions("v2.8.1", "2.8.1"))
        assertTrue(AppUpdater.compareSemanticVersions("2.2.9", "2.8.1") < 0)
    }

    @Test
    fun isUpdateAvailable_comparesVersionCodeAndSemanticVersion() {
        // Remote older versionCode (2.2.9 code 109 vs local 2.8.1 code 110) -> no update
        assertFalse(AppUpdater.isUpdateAvailable(110, "2.8.1", 109, "2.2.9"))
        // Remote newer versionCode -> update available
        assertTrue(AppUpdater.isUpdateAvailable(110, "2.8.1", 111, "2.8.2"))
        // Equal versionCode, newer semver -> update available
        assertTrue(AppUpdater.isUpdateAvailable(110, "2.8.1", 110, "2.8.2"))
        // Equal versionCode and semver -> no update
        assertFalse(AppUpdater.isUpdateAvailable(110, "2.8.1", 110, "2.8.1"))
        // Missing remote versionCode falls back cleanly to semver
        assertTrue(AppUpdater.isUpdateAvailable(110, "2.8.1", 0, "v2.9.0"))
        assertFalse(AppUpdater.isUpdateAvailable(110, "2.8.1", 0, "v2.8.0"))
    }
}
