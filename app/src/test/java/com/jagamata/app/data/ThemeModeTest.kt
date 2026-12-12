package com.jagamata.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Poin #5: mapping themeMode string ↔ [ThemeMode] ↔ keputusan dark.
 * Murni JVM — tanpa Android/DataStore.
 */
class ThemeModeTest {
    @Test
    fun defaultAdalahSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.DEFAULT)
        assertEquals("system", ThemeMode.DEFAULT.storageValue)
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage(null))
    }

    @Test
    fun fromStorageMenerimaNilaiValid() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage("system"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStorage("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStorage("dark"))
    }

    @Test
    fun fromStorageTakDikenalJatuhKeSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage(""))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage("DARK"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage("auto"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage(null))
    }

    @Test
    fun resolveDarkIkutiSistem() {
        assertTrue(ThemeMode.resolveDark(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(ThemeMode.resolveDark(ThemeMode.SYSTEM, systemDark = false))
    }

    @Test
    fun resolveDarkLightSelaluFalse() {
        assertFalse(ThemeMode.resolveDark(ThemeMode.LIGHT, systemDark = true))
        assertFalse(ThemeMode.resolveDark(ThemeMode.LIGHT, systemDark = false))
    }

    @Test
    fun resolveDarkDarkSelaluTrue() {
        assertTrue(ThemeMode.resolveDark(ThemeMode.DARK, systemDark = true))
        assertTrue(ThemeMode.resolveDark(ThemeMode.DARK, systemDark = false))
    }

    @Test
    fun roundTripStorageSetiapMode() {
        ThemeMode.values().forEach { mode ->
            assertEquals(mode, ThemeMode.fromStorage(mode.storageValue))
        }
    }
}
