package com.jagamata.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jagamata.app.detection.RiskReason
import com.jagamata.app.detection.warningTextRes
import com.jagamata.app.service.DetectionForegroundService
import com.jagamata.app.service.OverlayService
import com.jagamata.app.ui.theme.Ink
import com.jagamata.app.ui.theme.Sunny

/**
 * Banner peringatan in-app (poin #1): dipasang sebagai slot teratas di
 * MainActivity sehingga mendorong konten ke bawah — tidak menutupi judul
 * halaman seperti system overlay. Tinggi auto (wrap), kuning sesuai token
 * Sunny; teks mengikuti penyebab risiko ([RiskReason]). Tampil 5 detik
 * ([com.jagamata.app.service.AlertScheduler.BANNER_DISPLAY_MS]) lalu hilang;
 * langsung hilang saat state kembali OK (state null).
 */
@Composable
fun AppWarningBanner(
    state: OverlayService.RiskBannerState?,
    modifier: Modifier = Modifier,
) {
    if (state == null || !state.visible) return
    // Format arg diabaikan oleh teks cahaya/postur; dipakai teks jarak (%1$d cm).
    val text =
        stringResource(
            warningTextRes(state.reason),
            DetectionForegroundService.activeThresholds.closeEnterCm.toInt(),
        )
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(Sunny)
                // Edge-to-edge (targetSdk 35): latar kuning boleh di belakang status
                // bar, teks tetap di bawahnya — tidak tertutup jam/ikon status bar.
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            // Latar Sunny tetap kuning di mode gelap → teks Ink tetap (kontras AA).
            color = Ink,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}
