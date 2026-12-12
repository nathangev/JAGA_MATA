package com.jagamata.app.ui.parent

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jagamata.app.R
import com.jagamata.app.data.TimeIntegrity
import com.jagamata.app.detection.RiskLevel
import com.jagamata.app.ui.components.BottomNavBar
import com.jagamata.app.ui.components.JagaCard
import com.jagamata.app.ui.components.KikoExpression
import com.jagamata.app.ui.components.KikoImage
import com.jagamata.app.ui.components.Sparkle
import com.jagamata.app.ui.components.ZoneChip
import com.jagamata.app.ui.theme.Coral
import com.jagamata.app.ui.theme.Mint
import com.jagamata.app.ui.theme.Primary
import com.jagamata.app.ui.theme.Sunny
import com.jagamata.app.ui.theme.readableContentOn
import com.jagamata.app.ui.viewModel.DashboardViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 09 Dashboard Orang Tua — rework visual dari desain FigCraft 2669.
 * Data tetap dari [DashboardViewModel] (stats, siklus live, grafik harian).
 * Signature publik dipertahankan: onOpenSettings / onOpenReport.
 * [onTab] opsional untuk bottom nav (default no-op bila belum di-wire).
 */
@Composable
fun DashboardScreen(
    onOpenSettings: () -> Unit,
    onOpenReport: () -> Unit,
    onTab: (Int) -> Unit = {},
    onOpenChildProfile: () -> Unit = {},
    onOpenDailyStats: () -> Unit = {},
    // Poin #3: kontrol jeda hanya di Dashboard ortu (di balik PIN sesi ortu).
    onRequestPause: () -> Unit = {},
    onRequestResume: () -> Unit = {},
    pauseDialogVisible: Boolean = false,
    onChoosePauseDuration: (Long?) -> Unit = {},
    onPauseDialogDismiss: () -> Unit = {},
) {
    val viewModel: DashboardViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val state by viewModel.uiState.collectAsState()

    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = remember { com.jagamata.app.data.SettingsRepository(context) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val minDistanceFloat by settings.closeThresholdCm.collectAsState(initial = 30f)
    val luxThresholdFloat by settings.luxThreshold.collectAsState(initial = 150f)
    var stagedDistance by remember(minDistanceFloat) { mutableIntStateOf(minDistanceFloat.toInt()) }
    var isSavedFeedback by remember { mutableStateOf(false) }
    var showDistanceDialog by remember { mutableStateOf(false) }

    // Poin #3: state jeda persisten — menutup kasus proses mati di tengah jeda
    // (pausedSinceEpochMs in-memory hilang saat restart proses).
    var persistedPaused by remember { mutableStateOf(false) }
    LaunchedEffect(state.isMonitoring, state.pausedSinceEpochMs) {
        persistedPaused = runCatching { settings.pauseState().isPaused }.getOrDefault(false)
    }
    val isPausedNow = state.pausedSinceEpochMs > 0L || persistedPaused

    // M10/T9: muat statistik dengan ambang lux aktif (jendela 7 hari kalender).
    LaunchedEffect(luxThresholdFloat) { viewModel.refresh(luxThresholdFloat) }

    if (pauseDialogVisible) {
        PauseDurationDialog(
            onChoose = onChoosePauseDuration,
            onDismiss = onPauseDialogDismiss,
        )
    }

    if (showDistanceDialog) {
        var tempCm by remember { mutableFloatStateOf(minDistanceFloat) }
        AlertDialog(
            onDismissRequest = { showDistanceDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.hc_distance_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.hc_distance_dialog_desc_overlay),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IconButton(
                            onClick = { tempCm = (tempCm - 5f).coerceIn(20f, 50f) },
                            modifier = Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                        ) {
                            Icon(
                                Icons.Filled.Remove,
                                contentDescription = stringResource(R.string.hc_cd_minus_5_cm),
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }

                        Text(
                            text = stringResource(R.string.hc_cm_int, tempCm.toInt()),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )

                        IconButton(
                            onClick = { tempCm = (tempCm + 5f).coerceIn(20f, 50f) },
                            modifier = Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = stringResource(R.string.hc_cd_plus_5_cm),
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }

                    Slider(
                        value = tempCm,
                        onValueChange = { tempCm = it },
                        valueRange = 20f..50f,
                        steps = 5,
                        colors =
                            SliderDefaults.colors(
                                activeTrackColor = Primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                thumbColor = MaterialTheme.colorScheme.primary,
                            ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = stringResource(R.string.hc_distance_reco_short),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            settings.setCloseThresholdCm(tempCm)
                            stagedDistance = tempCm.toInt()
                            val msg = context.getString(R.string.hc_toast_distance_changed, tempCm.toInt())
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                        showDistanceDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Text(stringResource(R.string.save), color = MaterialTheme.colorScheme.onPrimary)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDistanceDialog = false }) {
                    Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onBackground)
                }
            },
        )
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState()),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 48.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header: judul + sparkle, maskot Kiko free-standing di kanan
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = stringResource(R.string.s09_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Sparkle(
                            modifier =
                                Modifier
                                    .padding(top = 2.dp)
                                    .size(14.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.s09_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                KikoImage(
                    expression = KikoExpression.SENANG,
                    modifier =
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenChildProfile),
                )
            }

            // Poin #10: peringatan manipulasi jam — muncul sebagai chip status
            // (token Sunny, pola sama dengan MonitoringStatusLine).
            val timeTampered by TimeIntegrity.tampered.collectAsState()
            if (timeTampered) {
                ZoneChip(
                    text = stringResource(R.string.time_tamper_warning),
                    containerColor = Sunny,
                )
            }

            WeeklyReportCard(
                state = state,
                thresholdCm = minDistanceFloat,
                onClick = onOpenDailyStats,
            )
            CycleCard(state = state)
            // Poin #3: aksi jeda/lanjut pemantauan — hanya terlihat saat relevan.
            PauseControlCard(
                isMonitoring = state.isMonitoring,
                isPaused = isPausedNow,
                onRequestPause = onRequestPause,
                onRequestResume = onRequestResume,
            )
            PausedSessionsCard(pausedCount = state.pausedSessionsToday)
            TipsCard()
            ShareButton(onClick = onOpenReport)
            MinDistanceCard(
                valueCm = stagedDistance,
                isSaved = isSavedFeedback,
                onDecrease = {
                    val next = (stagedDistance - 5).coerceIn(20, 50)
                    stagedDistance = next
                    scope.launch {
                        settings.setCloseThresholdCm(next.toFloat())
                        isSavedFeedback = true
                        delay(1500L)
                        isSavedFeedback = false
                    }
                },
                onIncrease = {
                    val next = (stagedDistance + 5).coerceIn(20, 50)
                    stagedDistance = next
                    scope.launch {
                        settings.setCloseThresholdCm(next.toFloat())
                        isSavedFeedback = true
                        delay(1500L)
                        isSavedFeedback = false
                    }
                },
                onSaveDistance = {
                    scope.launch {
                        settings.setCloseThresholdCm(stagedDistance.toFloat())
                        isSavedFeedback = true
                        delay(2000L)
                        isSavedFeedback = false
                    }
                },
                onEditClick = { showDistanceDialog = true },
                onOpenSettings = onOpenSettings,
            )
        }

        BottomNavBar(
            items = defaultBottomNavItems(),
            selectedIndex = 3,
            onSelect = onTab,
        )
    }
}

@Composable
private fun WeeklyReportCard(
    state: DashboardViewModel.UiState,
    thresholdCm: Float,
    onClick: (() -> Unit)? = null,
) {
    // M10: angka besar = rata-rata jarak 7 hari kalender (bukan siklus terakhir).
    val avgCm =
        state.avgDistance7DaysCm?.let { String.format(Locale.US, "%.0f cm", it) }
            ?: "-- cm"
    val statusLabel =
        if (state.lastCycle == null) {
            stringResource(R.string.hc_dashboard_status_no_data)
        } else {
            when (state.riskLevel) {
                RiskLevel.OK -> stringResource(R.string.s09_report_status_good)
                RiskLevel.WARNING -> stringResource(R.string.status_warning)
                RiskLevel.BLOCKED -> stringResource(R.string.status_blocked)
            }
        }
    val statusColor =
        if (state.lastCycle == null) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            when (state.riskLevel) {
                RiskLevel.OK -> Mint
                RiskLevel.WARNING -> Sunny
                RiskLevel.BLOCKED -> com.jagamata.app.ui.theme.Coral
            }
        }

    val cardModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    JagaCard(
        modifier = cardModifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.s09_report_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.s09_report_avg_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(13.dp))
                        .background(statusColor)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = avgCm,
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.s09_report_delta),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // T14: data riil saja — hari tanpa snapshot = celah (null), tanpa
        // DummyDailyCm dan tanpa estimasi jarak dari hitungan pelanggaran.
        val chartValues: List<Float?> = state.weeklyDistanceSeries
        val showEmptyState = chartValues.count { it != null } < 2

        // Grafik garis 7 hari + label ambang aktif
        Box {
            WeeklyLineChart(
                values = chartValues,
                thresholdCm = thresholdCm,
                emptyState = showEmptyState,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(90.dp),
            )
            Text(
                text = stringResource(R.string.s09_report_threshold, thresholdCm.toInt()),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 28.dp, end = 4.dp),
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // T14: label hari dari tanggal sebenarnya (inisial Indonesia), bukan
            // string statis "S S R K J S M".
            val dayLabels = state.weeklyDayLabels.ifEmpty { List(7) { "" } }
            dayLabels.forEach { d ->
                Text(
                    text = d,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Grafik garis mingguan: kurva halus biru #4A86E8 + titik ring + garis ambang
 * putus-putus (sumbu 20–60 cm). [values] = 7 titik harian; null = hari tanpa
 * data → garis DIPUTUS di celah (T14), bukan diisi angka karangan.
 */
@Composable
private fun WeeklyLineChart(
    values: List<Float?>,
    thresholdCm: Float,
    modifier: Modifier = Modifier,
    emptyState: Boolean = values.count { it != null } < 2,
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val padTop = 8f
            val padBottom = 8f
            val usableH = h - padTop - padBottom
            val vMin = 20f
            val vMax = 60f

            fun yOf(v: Float): Float = padTop + usableH * ((vMax - v.coerceIn(vMin, vMax)) / (vMax - vMin))

            // Garis putus-putus ambang
            val thresholdY = yOf(thresholdCm)
            val dash = 10f
            var x = 0f
            while (x < w) {
                drawLine(
                    color = Mint,
                    start = Offset(x, thresholdY),
                    end = Offset(minOf(x + dash, w), thresholdY),
                    strokeWidth = 2f,
                )
                x += dash * 2
            }

            val n = values.size
            if (n > 1) {
                val stepX = w / (n - 1)

                // Kurva per run berturut-turut berisi data — celah (null) memutus garis.
                var i = 0
                while (i < n) {
                    if (values[i] == null) {
                        i++
                        continue
                    }
                    val runStart = i
                    var runEnd = i
                    while (runEnd + 1 < n && values[runEnd + 1] != null) runEnd++
                    if (runEnd > runStart) {
                        val path = Path()
                        path.moveTo(runStart * stepX, yOf(values[runStart]!!))
                        for (j in runStart + 1..runEnd) {
                            val x0 = (j - 1) * stepX
                            val x1 = j * stepX
                            val y0 = yOf(values[j - 1]!!)
                            val y1 = yOf(values[j]!!)
                            path.cubicTo(x0 + stepX * 0.5f, y0, x1 - stepX * 0.5f, y1, x1, y1)
                        }
                        drawPath(path, color = Primary, style = Stroke(width = 3f))
                    }
                    i = runEnd + 1
                }

                // Titik ring untuk hari berisi data; titik terakhir di-highlight.
                val lastNonNull = values.indexOfLast { it != null }
                values.forEachIndexed { idx, v ->
                    if (v == null) return@forEachIndexed
                    val px = idx * stepX
                    val py = yOf(v)
                    if (idx == lastNonNull) {
                        drawCircle(color = Primary, radius = 7f, center = Offset(px, py))
                        drawCircle(color = surfaceColor, radius = 5.5f, center = Offset(px, py), style = Stroke(width = 3f))
                    } else {
                        drawCircle(color = surfaceColor, radius = 5f, center = Offset(px, py))
                        drawCircle(color = Primary, radius = 5f, center = Offset(px, py), style = Stroke(width = 3f))
                    }
                }
            }
        }
        if (emptyState) {
            Text(
                text = stringResource(R.string.hc_dashboard_week_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
private fun CycleCard(state: DashboardViewModel.UiState) {
    JagaCard(
        containerColor = MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.s09_cycle_active),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        MonitoringStatusLine(state = state)
        // Poin #10: caption jujur — hari offline menunggu verifikasi jam tepercaya.
        if (state.pendingVerificationDays > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text =
                    stringResource(
                        R.string.streak_pending_verification,
                        state.pendingVerificationDays,
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        val dist =
            state.lastCycle?.avgDistanceCm?.let { String.format(Locale.US, "%.0f cm", it) }
                ?: "-- cm"
        val lux =
            state.lastCycle?.avgLux?.let { String.format(Locale.US, "%.0f lux", it) }
                ?: "-- lux"
        val pitch =
            state.lastCycle?.maxPitchDeg?.let { String.format(Locale.US, "%.0f°", it) }
                ?: "--°"
        val risk =
            when (state.riskLevel) {
                RiskLevel.OK -> stringResource(R.string.zone_safe)
                RiskLevel.WARNING -> stringResource(R.string.zone_warn)
                RiskLevel.BLOCKED -> stringResource(R.string.zone_danger)
            }
        val timeLabel =
            state.lastCycle?.startedAtMs?.let {
                val sdf = java.text.SimpleDateFormat("HH:mm", Locale.getDefault())
                sdf.format(java.util.Date(it))
            } ?: stringResource(R.string.hc_dashboard_cycle_time_new)
        val line =
            if (state.lastCycle != null) {
                stringResource(R.string.hc_dashboard_cycle_line, timeLabel, dist, lux, pitch, risk)
            } else {
                stringResource(R.string.hc_dashboard_cycle_none)
            }
        Text(
            text = line,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.s09_cycle_meta),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/**
 * T5: baris status pemantauan sesungguhnya — "Pemantauan aktif" / "Dijeda sejak HH:mm" /
 * "Berhenti", dari [DetectionForegroundService.isRunning] + waktu jeda. Menggantikan
 * klaim statis "Siklus 1 menit — aktif" (audit V-S2).
 */
@Composable
private fun MonitoringStatusLine(state: DashboardViewModel.UiState) {
    val (text, color) =
        when {
            state.isMonitoring -> stringResource(R.string.monitoring_status_active) to Mint
            state.pausedSinceEpochMs > 0L ->
                stringResource(
                    R.string.monitoring_status_paused,
                    hhmm(state.pausedSinceEpochMs),
                ) to Sunny
            else -> stringResource(R.string.monitoring_status_stopped) to Coral
        }
    ZoneChip(text = text, containerColor = color)
}

/** Format HH:mm lokal untuk stempel waktu status. */
private fun hhmm(epochMs: Long): String = java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(epochMs))

/**
 * Poin #3: kartu aksi "Jeda Pemantauan" / "Lanjutkan Pemantauan" (token desain
 * JagaCard + ZoneChip/ikon lingkaran sama dengan kartu Dashboard lain).
 * Jeda hanya ditawarkan saat pemantauan berjalan; lanjut hanya saat dijeda.
 */
@Composable
private fun PauseControlCard(
    isMonitoring: Boolean,
    isPaused: Boolean,
    onRequestPause: () -> Unit,
    onRequestResume: () -> Unit,
) {
    when {
        isMonitoring -> {
            JagaCard(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onRequestPause),
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Sunny),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "⏸",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiary,
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.pause_action_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.pause_action_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }
        isPaused -> {
            JagaCard(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onRequestResume),
                containerColor = Mint,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "▶",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.pause_resume_action),
                            style = MaterialTheme.typography.titleMedium,
                            // Kartu Mint tetap hijau di mode gelap → onSecondary.
                            color = MaterialTheme.colorScheme.onSecondary,
                        )
                        Text(
                            text = stringResource(R.string.pause_resume_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Poin #3: pilihan durasi jeda — 15 menit / 30 menit / 1 jam / sampai manual.
 * [onChoose] menerima durasi ms, atau null untuk "sampai dilanjutkan manual".
 */
@Composable
private fun PauseDurationDialog(
    onChoose: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.pause_duration_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PauseDurationOption(stringResource(R.string.pause_duration_15m)) { onChoose(15 * 60_000L) }
                PauseDurationOption(stringResource(R.string.pause_duration_30m)) { onChoose(30 * 60_000L) }
                PauseDurationOption(stringResource(R.string.pause_duration_1h)) { onChoose(60 * 60_000L) }
                PauseDurationOption(stringResource(R.string.pause_duration_manual)) { onChoose(null) }
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.pause_duration_cancel), color = MaterialTheme.colorScheme.onBackground)
            }
        },
    )
}

@Composable
private fun PauseDurationOption(
    label: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().height(44.dp),
    ) {
        Text(label, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
    }
}

/** Transparansi jeda sesi hari ini (DEV-38) — selalu tampil, netral/positif bila nol. */
@Composable
private fun PausedSessionsCard(pausedCount: Int) {
    val hasPause = pausedCount > 0
    JagaCard(
        containerColor = if (hasPause) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (hasPause) Sunny else Mint),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "⏸",
                    style = MaterialTheme.typography.titleMedium,
                    color = readableContentOn(if (hasPause) Sunny else Mint),
                )
            }
            Text(
                text =
                    if (hasPause) {
                        stringResource(R.string.dashboard_paused_count, pausedCount)
                    } else {
                        stringResource(R.string.dashboard_paused_none)
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun TipsCard() {
    JagaCard(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Sunny),
                contentAlignment = Alignment.Center,
            ) {
                BulbIcon(modifier = Modifier.size(13.dp, 19.dp))
            }
            Column {
                Text(
                    text = stringResource(R.string.s09_tips_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.s09_tips_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

/** Bohlam line-art desain (stroke #12263A 2px) — path dari SVG 2669. */
@Composable
private fun BulbIcon(modifier: Modifier = Modifier) {
    val strokeColor = MaterialTheme.colorScheme.onBackground
    Canvas(modifier = modifier) {
        val sx = size.width / 12f
        val sy = size.height / 18f
        val path =
            Path().apply {
                // filamen
                moveTo(3f * sx, 15f * sy)
                lineTo(9f * sx, 15f * sy)
                moveTo(4f * sx, 18f * sy)
                lineTo(8f * sx, 18f * sy)
                // bohlam
                moveTo(6f * sx, 0f)
                cubicTo(2.7f * sx, 0f, 0f, 2.7f * sy, 0f, 6f * sy)
                cubicTo(0f, 8.2f * sy, 1.2f * sx, 10f * sy, 3f * sx, 11f * sy)
                lineTo(3f * sx, 12.5f * sy)
                lineTo(9f * sx, 12.5f * sy)
                lineTo(9f * sx, 11f * sy)
                cubicTo(10.8f * sx, 10f * sy, 12f * sx, 8.2f * sy, 12f * sx, 6f * sy)
                cubicTo(12f * sx, 2.7f * sy, 9.3f * sx, 0f, 6f * sx, 0f)
                close()
            }
        drawPath(path, color = strokeColor, style = Stroke(width = 2.dp.toPx()))
    }
}

@Composable
private fun ShareButton(onClick: () -> Unit) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(Mint)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.s09_share),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MinDistanceCard(
    valueCm: Int,
    isSaved: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onSaveDistance: () -> Unit,
    onEditClick: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenSettings: () -> Unit,
) {
    JagaCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.s09_min_distance_label),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.hc_dashboard_threshold_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundStepButton(onClick = onDecrease) {
                        Icon(
                            imageVector = Icons.Filled.Remove,
                            contentDescription = stringResource(R.string.cd_decrease_distance),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable(onClick = onEditClick)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = String.format(Locale.US, "%d cm", valueCm),
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.hc_dashboard_cd_edit_threshold),
                            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    RoundStepButton(onClick = onIncrease) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.cd_increase_distance),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onSaveDistance,
                shape = RoundedCornerShape(16.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = if (isSaved) Mint else MaterialTheme.colorScheme.primary,
                        contentColor = if (isSaved) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimary,
                    ),
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Filled.Check else Icons.Outlined.Save,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text =
                        if (isSaved) {
                            stringResource(R.string.distance_saved, valueCm)
                        } else {
                            stringResource(R.string.save_distance)
                        },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun RoundStepButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
