package com.myop.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test
    fun comparesVersions() {
        assertTrue(Updater.newer("v1.1", "1.0"))
        assertTrue(Updater.newer("1.10", "1.9"))
        assertTrue(Updater.newer("2", "1.9.9"))
        assertFalse(Updater.newer("v1.1", "1.1"))
        assertFalse(Updater.newer("1.0", "1.1"))
        assertFalse(Updater.newer("1.1.0", "1.1"))
    }
}
