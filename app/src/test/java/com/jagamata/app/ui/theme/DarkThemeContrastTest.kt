package com.jagamata.app.ui.theme

import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.jagamata.app.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Poin #5: pasangan teks utama palet gelap (token tokens.md + turunan di
 * Color.kt) lulus WCAG AA (≥ 4.5:1), dan helper konten di atas latar tetap.
 */
class DarkThemeContrastTest {
    private fun contrast(
        a: Color,
        b: Color,
    ): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertAa(
        name: String,
        fg: Color,
        bg: Color,
    ) {
        val ratio = contrast(fg, bg)
        assertTrue("$name kontras ${"%.2f".format(ratio)} < 4.5", ratio >= 4.5)
    }

    @Test
    fun `pasangan on-star palet gelap lulus AA`() {
        assertAa("onBackground/background", DarkOnSurface, DarkBackground)
        assertAa("onSurface/surface", DarkOnSurface, DarkSurface)
        assertAa("onSurface/surfaceContainerHigh", DarkOnSurface, DarkSurfaceHigh)
        assertAa("onSurfaceVariant/surface", DarkOnSurfaceVariant, DarkSurface)
        assertAa("onSurfaceVariant/surfaceVariant", DarkOnSurfaceVariant, DarkSurfaceAlt)
        assertAa("onPrimary/primary", DarkBackground, DarkPrimary)
        assertAa("primary sebagai teks/surface", DarkPrimary, DarkSurface)
        assertAa("primary sebagai teks/background", DarkPrimary, DarkBackground)
        assertAa("onSecondary/Mint", DarkBackground, Mint)
        assertAa("onTertiary/Sunny", Ink, Sunny)
        assertAa("onError/Coral", DarkBackground, Coral)
        assertAa("onTertiaryContainer/cream gelap", DarkOnSurface, DarkCream)
        assertAa("onPrimaryContainer/primaryContainer", DarkOnSurface, DarkSurfaceAlt)
    }

    @Test
    fun `brand Primary asli gagal AA di navy - alasan DarkPrimary`() {
        assertTrue(contrast(Color.White, Primary) < 4.5)
        assertTrue(contrast(Primary, DarkSurface) < 4.5)
    }

    @Test
    fun `onError terang Ink di atas Coral lulus AA`() {
        assertAa("onError light", Ink, Coral)
    }

    @Test
    fun `konten di atas latar warna tetap selalu terbaca`() {
        val containers = listOf(Mint, Sunny, Coral, Lavender, BlueTint, BlueTintDeep, Primary, DarkSurfaceAlt, SurfaceAlt, Ink, Background)
        for (c in containers) {
            assertAa("readableContentOn($c)", readableContentOn(c), c)
        }
        assertEquals(Ink, readableContentOn(Sunny))
        assertEquals(Background, readableContentOn(DarkSurfaceAlt))
    }

    @Test
    fun `uiMode mengikuti setelan tema aplikasi`() {
        val dayNormal = Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_NO
        val nightNormal = Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_YES
        assertEquals(dayNormal, uiModeForThemeMode(dayNormal, ThemeMode.SYSTEM))
        assertEquals(nightNormal, uiModeForThemeMode(nightNormal, ThemeMode.SYSTEM))
        assertEquals(nightNormal, uiModeForThemeMode(dayNormal, ThemeMode.DARK))
        assertEquals(dayNormal, uiModeForThemeMode(nightNormal, ThemeMode.LIGHT))
        // Bit tipe (TYPE_NORMAL) tidak ikut berubah.
        assertEquals(
            Configuration.UI_MODE_TYPE_NORMAL,
            uiModeForThemeMode(dayNormal, ThemeMode.DARK) and Configuration.UI_MODE_TYPE_MASK,
        )
    }
}
