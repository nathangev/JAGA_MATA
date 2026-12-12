package com.jagamata.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LightColors =
    lightColorScheme(
        // Brand #4A86E8 + teks putih hanya 3.6:1 → PrimaryDark (5.1:1, lulus AA);
        // juga lulus sebagai teks di Background (4.8:1). Lihat Color.kt.
        primary = PrimaryDark,
        onPrimary = Surface,
        secondary = Mint,
        onSecondary = Ink,
        secondaryContainer = SurfaceAlt,
        onSecondaryContainer = Ink,
        tertiary = Sunny,
        onTertiary = Ink,
        error = Coral,
        // Putih di atas Coral hanya 2.5:1 → Ink (6.1:1, lulus AA).
        onError = Ink,
        background = Background,
        onBackground = Ink,
        surface = Surface,
        onSurface = Ink,
        surfaceVariant = SurfaceAlt,
        onSurfaceVariant = InkSoft,
        // Peran M3 1.2+ (dialog/kartu/menu) — tanpa ini jatuh ke ungu baseline.
        surfaceTint = Primary,
        surfaceContainerLowest = Surface,
        surfaceContainerLow = Surface,
        surfaceContainer = Surface,
        surfaceContainerHigh = Surface,
        surfaceContainerHighest = SurfaceAlt,
        surfaceBright = Surface,
        surfaceDim = Background,
        inverseSurface = Ink,
        inverseOnSurface = Background,
        inversePrimary = DarkPrimary,
        outline = Divider,
        outlineVariant = Divider,
        // Kartu hangat (token Accent/Cream) → tertiaryContainer
        tertiaryContainer = Cream,
        onTertiaryContainer = Ink,
        primaryContainer = SurfaceAlt,
        onPrimaryContainer = Ink,
    )

/**
 * Palet gelap dari token desain (`.mimocode/design_refs/foundations/tokens.md`):
 * Background `#0F1B2D`, Surface `#1A2A42` (Mode Dark). Semua pasangan teks
 * `on*` lulus WCAG AA (≥ 4.5:1) — rasio tercatat di Color.kt.
 * Primary dicerahkan ([DarkPrimary]) karena brand `#4A86E8` < 4.5:1 di navy.
 */
private val DarkColors =
    darkColorScheme(
        primary = DarkPrimary,
        onPrimary = DarkBackground,
        secondary = Mint,
        onSecondary = DarkBackground,
        secondaryContainer = DarkSurfaceAlt,
        onSecondaryContainer = DarkOnSurface,
        tertiary = Sunny,
        onTertiary = Ink,
        error = Coral,
        onError = DarkBackground,
        background = DarkBackground,
        onBackground = DarkOnSurface,
        surface = DarkSurface,
        onSurface = DarkOnSurface,
        surfaceVariant = DarkSurfaceAlt,
        onSurfaceVariant = DarkOnSurfaceVariant,
        surfaceTint = DarkPrimary,
        surfaceContainerLowest = DarkBackground,
        surfaceContainerLow = DarkSurface,
        surfaceContainer = DarkSurface,
        surfaceContainerHigh = DarkSurfaceHigh,
        surfaceContainerHighest = DarkSurfaceAlt,
        surfaceBright = DarkSurfaceAlt,
        surfaceDim = DarkBackground,
        inverseSurface = Background,
        inverseOnSurface = Ink,
        inversePrimary = PrimaryDark,
        outline = DarkOutline,
        outlineVariant = DarkOutline,
        tertiaryContainer = DarkCream,
        onTertiaryContainer = DarkOnSurface,
        primaryContainer = DarkSurfaceAlt,
        onPrimaryContainer = DarkOnSurface,
    )

/**
 * Token semantik UI (bukan aksen brand) yang mengikuti skema aktif.
 * Nama sengaja sama dengan token Color.kt lama supaya pemanggilan di layar
 * cukup `MaterialTheme.colorScheme` — tanpa ubah perilaku.
 */
data class JagaSemanticColors(
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val cream: Color,
    val primaryDeep: Color,
    // Teks status aksen (chip "terbuka"/"terkunci") — lulus AA per mode.
    val successText: Color = MintText,
    val dangerText: Color = CoralText,
)

private val LocalJagaSemantic =
    staticCompositionLocalOf {
        JagaSemanticColors(
            background = Background,
            onBackground = Ink,
            surface = Surface,
            onSurface = Ink,
            surfaceVariant = SurfaceAlt,
            onSurfaceVariant = InkSoft,
            outline = Divider,
            cream = Cream,
            primaryDeep = PrimaryDark,
        )
    }

/** Ambil token semantik sesuai mode aktif (harus dipanggil dari @Composable). */
@Composable
@ReadOnlyComposable
fun jagaColors(): JagaSemanticColors = LocalJagaSemantic.current

// Radius variabel "Radius" desain: 14/16/20/22/24/32 (tidak ada < 12); kartu standar 24
val JagaMataShapes =
    Shapes(
        extraSmall = RoundedCornerShape(14.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

@Composable
fun JagaMataTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val semantic =
        if (darkTheme) {
            JagaSemanticColors(
                background = DarkBackground,
                onBackground = DarkOnSurface,
                surface = DarkSurface,
                onSurface = DarkOnSurface,
                surfaceVariant = DarkSurfaceAlt,
                onSurfaceVariant = DarkOnSurfaceVariant,
                outline = DarkOutline,
                cream = DarkCream,
                primaryDeep = DarkPrimaryDeep,
                successText = DarkMintText,
                dangerText = DarkCoralText,
            )
        } else {
            JagaSemanticColors(
                background = Background,
                onBackground = Ink,
                surface = Surface,
                onSurface = Ink,
                surfaceVariant = SurfaceAlt,
                onSurfaceVariant = InkSoft,
                outline = Divider,
                cream = Cream,
                primaryDeep = PrimaryDark,
            )
        }
    SyncSystemBars(background = colorScheme.background, darkTheme = darkTheme)
    CompositionLocalProvider(LocalJagaSemantic provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = JagaMataTypography,
            shapes = JagaMataShapes,
            content = content,
        )
    }
}

/**
 * Poin #5: status bar & navigation bar ikut tema aktif (setelan aplikasi bisa
 * berbeda dari sistem) — tanpa ini bar tetap terang dari `themes.xml` saat
 * pengguna memilih Gelap di aplikasi.
 */
@Composable
private fun SyncSystemBars(
    background: Color,
    darkTheme: Boolean,
) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        // Overlay XML (di luar Compose) membaca setelan tema dari cache ini.
        AppThemeModeCache.ensureObserving(view.context)
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        @Suppress("DEPRECATION")
        window.statusBarColor = background.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = background.toArgb()
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
    }
}
