package com.jagamata.app.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.jagamata.app.R
import com.jagamata.app.data.AppDatabase
import com.jagamata.app.data.DebugTimeOffset
import com.jagamata.app.data.appClock
import com.jagamata.app.data.entity.CheckSnapshot
import com.jagamata.app.data.localDayEpoch
import com.jagamata.app.data.localDayStartMs
import kotlinx.coroutines.launch
import java.util.TimeZone

private const val DAY_MS = 86_400_000L
private const val DUMMY_DAYS = 5

/**
 * Panel Time Travel — HANYA dipanggil dari [DebugGallery] yang sudah ter-gate
 * BuildConfig.DEBUG. Offset disimpan di [DebugTimeOffset] (debug-only object);
 * tidak mengubah [com.jagamata.app.data.SystemAppClock] untuk production.
 */
@Composable
fun TimeTravelDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var offsetDays by remember {
        mutableIntStateOf((DebugTimeOffset.offsetMs / DAY_MS).toInt())
    }
    var status by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.time_travel_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.time_travel_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.time_travel_offset_label, offsetDays),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                // Geser ±N hari: −7 / −1 / 0 / +1 / +7
                val shifts = listOf(-7, -1, 0, 1, 7)
                shifts.chunked(3).forEach { rowShifts ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        rowShifts.forEach { delta ->
                            OutlinedButton(
                                onClick = {
                                    offsetDays = (offsetDays + delta).coerceIn(-30, 30)
                                    DebugTimeOffset.offsetMs = offsetDays * DAY_MS
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text =
                                        when {
                                            delta == 0 -> stringResource(R.string.time_travel_reset)
                                            delta > 0 -> stringResource(R.string.time_travel_plus, delta)
                                            else -> stringResource(R.string.time_travel_minus, -delta)
                                        },
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        scope.launch {
                            val inserted =
                                insertDummySnapshotsPerDay(
                                    database = AppDatabase.getInstance(context),
                                    days = DUMMY_DAYS,
                                    // #9: clock aplikasi (DEBUG = jam tepercaya + offset Time Travel).
                                    nowMs = appClock().now(),
                                    zone = appClock().zone(),
                                )
                            status =
                                context.getString(R.string.time_travel_dummy_done, inserted)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                        ),
                ) {
                    Text(stringResource(R.string.time_travel_fill_dummy))
                }

                status?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Text(stringResource(R.string.time_travel_close))
                }
            }
        }
    }
}

/**
 * Insert 1 [CheckSnapshot] dummy per hari (sampleCount > 0) untuk [days] hari
 * kalender lokal yang berakhir pada "hari ini" menurut [nowMs]/[zone].
 * @return jumlah baris yang disisipkan.
 */
internal suspend fun insertDummySnapshotsPerDay(
    database: AppDatabase,
    days: Int,
    nowMs: Long,
    zone: TimeZone,
): Int {
    val today = localDayEpoch(nowMs, zone)
    var inserted = 0
    for (offset in 0 until days) {
        val dayEpoch = today - offset
        val ts = localDayStartMs(dayEpoch, zone) + 12 * 3_600_000L
        database.snapshotDao().insert(
            CheckSnapshot(
                timestampMs = ts,
                cycleDurationMs = 60_000,
                sampleCount = 5,
                noFaceCount = 0,
                minDistanceCm = 30f,
                avgDistanceCm = 42f,
                maxDistanceCm = 55f,
                avgLux = 320f,
                maxPitchDeg = 8f,
                violations = "",
                dayEpoch = dayEpoch,
                // Debug saja: fixture Time Travel dianggap terverifikasi agar
                // uji streak tetap bisa memakai dummy ini (poin #10).
                verifiedAtMs = ts,
            ),
        )
        inserted++
    }
    return inserted
}
