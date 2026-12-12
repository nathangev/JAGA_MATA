package com.jagamata.app.ui.parent

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.jagamata.app.R
import com.jagamata.app.data.AppClock
import com.jagamata.app.data.AppDatabase
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.data.appClock
import com.jagamata.app.data.entity.DailyStats
import com.jagamata.app.data.localDayEpoch
import com.jagamata.app.report.ReportGenerator
import com.jagamata.app.ui.components.JagaCard
import com.jagamata.app.ui.theme.Coral
import com.jagamata.app.ui.theme.Mint
import com.jagamata.app.ui.theme.Primary
import com.jagamata.app.ui.theme.Sunny
import java.io.File
import java.io.FileOutputStream

/**
 * Laporan mingguan (PRD US-12, DEV-23, Blueprint D1):
 * - Membaca data riil dari Room Database.
 * - Ekspor Dokumen Klinis Asli PDF (untuk konsultasi dokter spesialis mata).
 * - Ekspor Ringkasan Gambar PNG (untuk WhatsApp / Status Media Sosial).
 */
@Composable
fun WeeklyReportScreen(
    onBack: () -> Unit,
    clock: AppClock = appClock(),
) {
    val context = LocalContext.current
    val settings = remember { SettingsRepository(context) }
    val childName by settings.childName.collectAsState(initial = stringResource(R.string.hc_default_child_name))
    val childAge by settings.childAge.collectAsState(initial = 8)
    // M13: ambang PDF harus dari nilai AKTIF SettingsRepository, bukan hardcoded.
    val closeThresholdCm by settings.closeThresholdCm.collectAsState(initial = SettingsRepository.DEFAULT_CLOSE_CM)
    val luxThreshold by settings.luxThreshold.collectAsState(initial = SettingsRepository.DEFAULT_LUX)

    var dailyList by remember { mutableStateOf<List<DailyStats>>(emptyList()) }

    // #9: "hari ini" untuk jendela laporan diinjeksi via AppClock.
    LaunchedEffect(clock) {
        val db = AppDatabase.getInstance(context)
        // M11: "7 hari terakhir" = 7 tanggal kalender lokal terakhir (celah =
        // tanpa baris), bukan 7 baris terakhir — hari tanpa rollup tidak
        // menggeser jendela, dan hari ini ikut tercakup bila barisnya ada.
        val todayKey = localDayEpoch(clock.now(), clock.zone())
        dailyList = db.dailyDao().getSince(todayKey - 6)
    }

    val hasEnoughData = dailyList.isNotEmpty()

    val periodLabel = stringResource(R.string.hc_report_period_last_7_days)
    val summary =
        remember(dailyList, periodLabel) {
            ReportGenerator.summarize(dailyList, periodLabel = periodLabel)
        }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.onboarding_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = stringResource(R.string.weekly_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.weekly_subtitle, childName, childAge),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                )
            }
        }

        // Kartu Ringkasan Utama (atau pesan "belum cukup data" bila belum ada riwayat)
        if (hasEnoughData) {
            JagaCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Text(
                    text = stringResource(R.string.weekly_compliance_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatBadge(title = stringResource(R.string.weekly_total_sessions), value = "${summary.totalCycles}", color = Primary)
                    StatBadge(
                        title = stringResource(R.string.weekly_too_close),
                        value = stringResource(R.string.weekly_times_value, summary.totalCloseViolations),
                        color = if (summary.totalCloseViolations > 5) Coral else Mint,
                    )
                    StatBadge(
                        title = stringResource(R.string.weekly_dark_room),
                        value = stringResource(R.string.weekly_minutes_value, summary.totalDarkMinutes),
                        color = if (summary.totalDarkMinutes > 20) Sunny else Mint,
                    )
                }
            }
        } else {
            JagaCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Text(
                    text = stringResource(R.string.weekly_compliance_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.report_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                )
            }
        }

        // Kotak Informasi Validasi Medis
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.weekly_clinical_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.weekly_clinical_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }

        // Tombol Ekspor PDF (nonaktif bila belum ada data — tidak pernah melaporkan angka karangan)
        Button(
            onClick = { shareReportPdf(context, summary, childName, childAge, closeThresholdCm, luxThreshold) },
            enabled = hasEnoughData,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(26.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.weekly_share_pdf),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }

        // Tombol Ekspor WhatsApp (Gambar) (nonaktif bila belum ada data)
        Button(
            onClick = { shareReportPng(context, summary) },
            enabled = hasEnoughData,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint),
            shape = RoundedCornerShape(26.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.weekly_share_whatsapp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondary,
            )
        }

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            Text(
                text = stringResource(R.string.close),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun StatBadge(
    title: String,
    value: String,
    color: Color,
) {
    Column(
        modifier =
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = color,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
        )
    }
}

/** Bagikan dokumen PDF ke WhatsApp / arsip ortu / diskusi dengan tenaga kesehatan. */
private fun shareReportPdf(
    context: Context,
    summary: ReportGenerator.ReportSummary,
    childName: String,
    childAge: Int,
    closeThresholdCm: Float,
    luxThreshold: Float,
) {
    val file =
        ReportGenerator.renderPdf(
            context = context,
            summary = summary,
            childName = childName,
            childAge = childAge,
            closeThresholdCm = closeThresholdCm,
            luxThreshold = luxThreshold,
        )
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.hc_report_share_pdf_subject, childName))
            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.hc_report_share_pdf_text, childName))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    runCatching {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.hc_report_share_pdf_chooser)))
    }
}

/** Bagikan ringkasan grafik PNG ke WhatsApp / media sosial. */
private fun shareReportPng(
    context: Context,
    summary: ReportGenerator.ReportSummary,
) {
    val bitmap: Bitmap = ReportGenerator.renderPng(summary)
    val dir = File(context.cacheDir, "reports").apply { mkdirs() }
    val file = File(dir, "laporan_mingguan_jagamata.png")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, ReportGenerator.summaryText(summary))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    runCatching {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.report_share)))
    }
}
