package com.jagamata.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.jagamata.app.R
import com.jagamata.app.ui.theme.SurfaceAlt

/** Varian ekspresi Kiko sesuai component set desain (Ekspresi=…). */
enum class KikoExpression(
    @DrawableRes val res: Int,
) {
    NETRAL(R.drawable.kiko_netral),
    SENANG(R.drawable.kiko_senang),
    FOKUS(R.drawable.kiko_fokus),
    KAGET(R.drawable.kiko_kaget),
    BANGGA(R.drawable.kiko_bangga),
    NGANTUK(R.drawable.kiko_ngantuk),
    SENANG_KACAMATA(R.drawable.kiko_senang_kacamata),
    FOKUS_PENGARIS(R.drawable.kiko_fokus_penggaris),
}

/**
 * Maskot Kiko — aset persis dari FigCraft (component set "Kiko", scale 4x).
 * Ganti semua Canvas/drawable mascot lama dengan composable ini.
 *
 * Poin #5: badan Kiko biru (#4A86E8) dan sayap/Zzz biru tua kurang terbaca di
 * background navy mode gelap → [halo] (default otomatis saat tema gelap)
 * menggambar lingkaran cahaya lembut di belakang PNG.
 */
@Composable
fun KikoImage(
    modifier: Modifier = Modifier,
    expression: KikoExpression = KikoExpression.SENANG,
    contentDescription: String? = null,
    halo: Boolean = MaterialTheme.colorScheme.background.luminance() < DARK_LUMINANCE_THRESHOLD,
) {
    val haloModifier =
        if (halo) {
            Modifier.drawBehind {
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            colorStops =
                                arrayOf(
                                    0f to SurfaceAlt.copy(alpha = HALO_CORE_ALPHA),
                                    HALO_SOLID_STOP to SurfaceAlt.copy(alpha = HALO_EDGE_ALPHA),
                                    1f to Color.Transparent,
                                ),
                            center = center,
                            radius = size.minDimension * HALO_RADIUS_FACTOR,
                        ),
                    radius = size.minDimension * HALO_RADIUS_FACTOR,
                    center = center,
                )
            }
        } else {
            Modifier
        }
    Image(
        painter = painterResource(expression.res),
        contentDescription = contentDescription,
        modifier = modifier.then(haloModifier),
        contentScale = ContentScale.Fit,
    )
}

private const val DARK_LUMINANCE_THRESHOLD = 0.5f
private const val HALO_RADIUS_FACTOR = 0.58f
private const val HALO_SOLID_STOP = 0.72f
private const val HALO_CORE_ALPHA = 0.55f
private const val HALO_EDGE_ALPHA = 0.35f
