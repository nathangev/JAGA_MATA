package com.jagamata.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kontras mode TERANG (WCAG AA ≥ 4.5:1): tombol `primary` + teks putih, primary
 * sebagai teks, dan teks chip status Mint/Coral di dialog Hadiah.
 */
class LightThemeContrastTest {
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

    // Dialog M3 `tonalElevation = 6.dp` ≈ 11% surfaceTint di atas surface.
    private fun dialogSurface(
        tint: Color,
        surface: Color,
    ): Color = tint.copy(alpha = 0.11f).compositeOver(surface)

    @Test
    fun `tombol primary terang - teks putih lulus AA`() {
        // Light scheme: primary = PrimaryDark, onPrimary = Surface (putih).
        assertAa("onPrimary/primary", Surface, PrimaryDark)
        assertAa("primary sebagai teks/background", PrimaryDark, Background)
        assertAa("primary sebagai teks/surface", PrimaryDark, Surface)
        assertAa("primary sebagai teks/cream", PrimaryDark, Cream)
    }

    @Test
    fun `brand Primary dengan teks putih gagal AA - alasan PrimaryDark`() {
        assertTrue(contrast(Surface, Primary) < 4.5)
    }

    @Test
    fun `pasangan on-star palet terang lulus AA`() {
        assertAa("onBackground/background", Ink, Background)
        assertAa("onSurface/surface", Ink, Surface)
        assertAa("onSecondary/Mint", Ink, Mint)
        assertAa("onTertiary/Sunny", Ink, Sunny)
        assertAa("onError/Coral", Ink, Coral)
        assertAa("onTertiaryContainer/cream", Ink, Cream)
        assertAa("onPrimaryContainer/primaryContainer", Ink, SurfaceAlt)
    }

    @Test
    fun `teks chip Hadiah terang lulus AA - Mint Coral asli tidak`() {
        val dialog = dialogSurface(Primary, Surface)
        val mintChip = Mint.copy(alpha = 0.2f).compositeOver(dialog)
        val coralChip = Coral.copy(alpha = 0.15f).compositeOver(dialog)
        assertAa("MintText/chip Mint", MintText, mintChip)
        assertAa("CoralText/chip Coral", CoralText, coralChip)
        assertAa("MintText/surface", MintText, Surface)
        assertAa("CoralText/surface", CoralText, Surface)
        assertTrue(contrast(Mint, mintChip) < 4.5)
        assertTrue(contrast(Coral, coralChip) < 4.5)
    }

    @Test
    fun `teks chip Hadiah gelap lulus AA`() {
        val dialog = dialogSurface(DarkPrimary, DarkSurface)
        assertAa("DarkMintText/chip Mint", DarkMintText, Mint.copy(alpha = 0.2f).compositeOver(dialog))
        assertAa("DarkCoralText/chip Coral", DarkCoralText, Coral.copy(alpha = 0.15f).compositeOver(dialog))
    }
}
