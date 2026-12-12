package com.jagamata.app.ui.parent

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jagamata.app.R
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.ui.components.JagaCard
import com.jagamata.app.ui.components.KikoExpression
import com.jagamata.app.ui.components.KikoImage
import com.jagamata.app.ui.components.Sparkle
import com.jagamata.app.ui.theme.BlueTint
import com.jagamata.app.ui.theme.BlueTintDeep
import com.jagamata.app.ui.theme.Primary
import com.jagamata.app.ui.theme.Sunny
import com.jagamata.app.ui.theme.readableContentOn
import kotlinx.coroutines.launch

/**
 * 08 Profil Anak — kartu profil, target harian, pengaturan sensitif.
 * Tanpa bottom nav (ikut desain). Tombol pengaturan → [onOpenSettings].
 * CTA outline bottom-anchored mengikuti geometri desain (y698–758 dari 852).
 */
@Composable
fun ChildProfileScreen(
    onBack: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { SettingsRepository(context) }
    val childName by settings.childName.collectAsState(initial = stringResource(R.string.hc_default_child_name))
    val childAge by settings.childAge.collectAsState(initial = 8)
    val childGrade by settings.childGrade.collectAsState(initial = stringResource(R.string.s08_grade))
    val closeThresholdCm by settings.closeThresholdCm.collectAsState(initial = 30f)
    val dailyLimitMinutes by settings.dailyLimitMinutes.collectAsState(initial = 60)

    var showEditDialog by remember { mutableStateOf(false) }
    var showSensitiveDialog by remember { mutableStateOf(false) }

    var inputName by remember { mutableStateOf(childName) }
    var inputAge by remember { mutableStateOf(childAge.toString()) }
    var inputGrade by remember { mutableStateOf(childGrade) }
    var inputDistanceCm by remember { mutableFloatStateOf(closeThresholdCm) }
    var inputLimitMinutes by remember { mutableIntStateOf(dailyLimitMinutes) }

    if (showEditDialog) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.hc_profile_edit_title),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.hc_profile_edit_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                    )
                    OutlinedTextField(
                        value = inputName,
                        onValueChange = { inputName = it },
                        label = { Text(stringResource(R.string.hc_profile_field_nickname)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = inputAge,
                        onValueChange = { inputAge = it.filter { c -> c.isDigit() } },
                        label = { Text(stringResource(R.string.hc_profile_field_age)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = inputGrade,
                        onValueChange = { inputGrade = it },
                        label = { Text(stringResource(R.string.hc_profile_field_grade)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    // Stepper Jarak Minimum
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.hc_profile_min_distance),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = stringResource(R.string.hc_profile_min_distance_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { inputDistanceCm = (inputDistanceCm - 5f).coerceIn(20f, 50f) },
                                modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                            ) {
                                Icon(
                                    Icons.Filled.Remove,
                                    contentDescription = stringResource(R.string.hc_cd_minus_5_cm),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                            Text(
                                text = stringResource(R.string.hc_cm_int, inputDistanceCm.toInt()),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            IconButton(
                                onClick = { inputDistanceCm = (inputDistanceCm + 5f).coerceIn(20f, 50f) },
                                modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                            ) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = stringResource(R.string.hc_cd_plus_5_cm),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedAge = inputAge.toIntOrNull()?.coerceIn(3, 17) ?: 8
                        scope.launch {
                            settings.setChildName(inputName.trim().ifEmpty { context.getString(R.string.hc_default_child_name) })
                            settings.setChildAge(parsedAge)
                            settings.setChildGrade(inputGrade.trim().ifEmpty { context.getString(R.string.s08_grade) })
                            settings.setCloseThresholdCm(inputDistanceCm)
                            Toast.makeText(context, context.getString(R.string.hc_profile_toast_saved), Toast.LENGTH_SHORT).show()
                        }
                        showEditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Text(stringResource(R.string.save), color = MaterialTheme.colorScheme.onPrimary)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showEditDialog = false }) {
                    Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onBackground)
                }
            },
        )
    }

    if (showSensitiveDialog) {
        var tempDistanceCm by remember { mutableFloatStateOf(closeThresholdCm) }
        var tempLimitMin by remember { mutableIntStateOf(dailyLimitMinutes) }

        AlertDialog(
            onDismissRequest = { showSensitiveDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.hc_profile_sensitive_title),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = stringResource(R.string.hc_profile_sensitive_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                    )

                    // Jarak Minimum
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                                .padding(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.hc_profile_min_distance),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = stringResource(R.string.hc_profile_min_distance_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { tempDistanceCm = (tempDistanceCm - 5f).coerceIn(20f, 50f) },
                                    modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                                ) {
                                    Icon(
                                        Icons.Filled.Remove,
                                        contentDescription = stringResource(R.string.hc_cd_minus_5_cm),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.hc_cm_int, tempDistanceCm.toInt()),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                                IconButton(
                                    onClick = { tempDistanceCm = (tempDistanceCm + 5f).coerceIn(20f, 50f) },
                                    modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = stringResource(R.string.hc_cd_plus_5_cm),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Slider(
                            value = tempDistanceCm,
                            onValueChange = { tempDistanceCm = it },
                            valueRange = 20f..50f,
                            steps = 5,
                            colors =
                                SliderDefaults.colors(
                                    activeTrackColor = Primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surface,
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Batas Waktu Bermain
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                                .padding(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.hc_profile_play_limit),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = stringResource(R.string.hc_profile_play_limit_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { tempLimitMin = (tempLimitMin - 15).coerceIn(15, 180) },
                                    modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                                ) {
                                    Icon(
                                        Icons.Filled.Remove,
                                        contentDescription = stringResource(R.string.hc_cd_minus_15_min),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.hc_minutes_short_int, tempLimitMin),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                                IconButton(
                                    onClick = { tempLimitMin = (tempLimitMin + 15).coerceIn(15, 180) },
                                    modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = stringResource(R.string.hc_cd_plus_15_min),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            settings.setCloseThresholdCm(tempDistanceCm)
                            settings.setDailyLimitMinutes(tempLimitMin)
                            val msg = context.getString(R.string.hc_profile_toast_distance_set, tempDistanceCm.toInt())
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                        showSensitiveDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Text(stringResource(R.string.save), color = MaterialTheme.colorScheme.onPrimary)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showSensitiveDialog = false }) {
                    Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onBackground)
                }
            },
        )
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
        ) {
            // Header: tombol back + judul tengah
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 48.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier =
                        Modifier
                            .align(Alignment.CenterStart)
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
                Text(
                    text = stringResource(R.string.s08_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 56.dp),
                )
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                ProfileCard(
                    childName = childName,
                    childAge = childAge,
                    childGrade = childGrade,
                    onEditClick = {
                        inputName = childName
                        inputAge = childAge.toString()
                        inputGrade = childGrade
                        inputDistanceCm = closeThresholdCm
                        inputLimitMinutes = dailyLimitMinutes
                        showEditDialog = true
                    },
                )
                TargetCard(
                    dailyLimitMinutes = dailyLimitMinutes,
                    onClick = { showSensitiveDialog = true },
                )
                SensitiveSettingsCard(
                    closeThresholdCm = closeThresholdCm.toInt(),
                    dailyLimitMinutes = dailyLimitMinutes,
                    onEditClick = { showSensitiveDialog = true },
                )
            }
        }

        // CTA bottom-anchored (desain: y698–758 → margin bawah rapat ke kartu ~4% screen height)
        OpenSettingsButton(
            onClick = onOpenSettings,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 20.dp, end = 20.dp, bottom = 56.dp),
        )

        // Awan dekorasi kanan bawah
        CloudDecoration(
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 24.dp),
        )
    }
}

@Composable
private fun ProfileCard(
    childName: String,
    childAge: Int,
    childGrade: String,
    onEditClick: () -> Unit,
) {
    JagaCard(contentPadding = PaddingValues(vertical = 24.dp, horizontal = 16.dp)) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Sparkle emas kiri
            Sparkle(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 40.dp, top = 48.dp)
                        .size(12.dp),
            )
            // Sparkle emas kanan atas
            Sparkle(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 36.dp, top = 8.dp)
                        .size(16.dp),
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Avatar R/Inisial
                val initialChar = (childName.firstOrNull() ?: 'S').uppercaseChar().toString()
                Box(
                    modifier =
                        Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(Sunny)
                            .border(4.dp, MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initialChar,
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onTertiary,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.hc_profile_child_name, childName),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InfoChip(text = stringResource(R.string.hc_profile_child_age, childAge))
                    InfoChip(text = childGrade)
                }
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onEditClick,
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.hc_profile_edit_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }
    }
}

/**
 * Pill info: fill krem #FFF6E9 + bintang outline (stroke ink 2) — sesuai SVG 2581.
 */
@Composable
private fun InfoChip(text: String) {
    Row(
        modifier =
            Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.tertiaryContainer)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlineStar(modifier = Modifier.size(14.dp, 13.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** Bintang 5 sudut outline (path SVG pill, stroke #12263A 2px). */
@Composable
private fun OutlineStar(modifier: Modifier = Modifier) {
    val strokeColor = MaterialTheme.colorScheme.onBackground
    Canvas(modifier = modifier) {
        val sx = size.width / 13.2f
        val sy = size.height / 12.525f
        val path =
            Path().apply {
                moveTo(6.6f * sx, 0f)
                lineTo(8.625f * sx, 4.2f * sy)
                lineTo(13.2f * sx, 4.8f * sy)
                lineTo(9.9f * sx, 7.95f * sy)
                lineTo(10.725f * sx, 12.525f * sy)
                lineTo(6.6f * sx, 10.35f * sy)
                lineTo(2.475f * sx, 12.525f * sy)
                lineTo(3.3f * sx, 7.95f * sy)
                lineTo(0f, 4.8f * sy)
                lineTo(4.575f * sx, 4.2f * sy)
                close()
            }
        drawPath(path, color = strokeColor, style = Stroke(width = 2.dp.toPx()))
    }
}

@Composable
private fun TargetCard(
    dailyLimitMinutes: Int = 60,
    onClick: () -> Unit = {},
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.horizontalGradient(listOf(BlueTint, BlueTintDeep)))
                .clickable(onClick = onClick),
    ) {
        Column(
            modifier =
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp, end = 120.dp),
        ) {
            Text(
                text = stringResource(R.string.s08_target_label),
                style = MaterialTheme.typography.bodySmall,
                // Gradien hero tetap terang di mode gelap → teks Ink tetap.
                color = readableContentOn(BlueTint),
            )
            Text(
                text = stringResource(R.string.hc_minutes_int, dailyLimitMinutes),
                style = MaterialTheme.typography.displayMedium,
                color = readableContentOn(BlueTint),
            )
            Text(
                text = stringResource(R.string.s08_target_desc),
                style = MaterialTheme.typography.bodySmall,
                color = readableContentOn(BlueTint),
            )
        }
        // Kiko free-standing di kanan (tanpa disc biru)
        KikoImage(
            expression = KikoExpression.SENANG,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp)
                    .size(80.dp),
        )
    }
}

@Composable
private fun SensitiveSettingsCard(
    closeThresholdCm: Int = 30,
    dailyLimitMinutes: Int = 60,
    onEditClick: () -> Unit = {},
) {
    JagaCard(
        modifier = Modifier.clickable(onClick = onEditClick),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.s08_sensitive_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.hc_profile_sensitive_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            IconButton(
                onClick = onEditClick,
                modifier = Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.hc_profile_cd_edit_sensitive),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        SettingsRow(
            label = stringResource(R.string.s08_row_limit),
            value = stringResource(R.string.hc_minutes_int, dailyLimitMinutes),
        )
        Spacer(modifier = Modifier.height(18.dp))
        SettingsRow(
            label = stringResource(R.string.s08_row_distance),
            value = stringResource(R.string.hc_cm_int, closeThresholdCm),
        )
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OpenSettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier =
            modifier
                .fillMaxWidth()
                .height(60.dp),
        shape = RoundedCornerShape(30.dp),
        border = BorderStroke(2.dp, Primary),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
            ),
    ) {
        Text(
            text = stringResource(R.string.s08_open_settings),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun CloudDecoration(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(56.dp, 32.dp)) {
        val w = size.width
        val h = size.height
        drawCircle(color = Color.White, radius = h * 0.45f, center = androidx.compose.ui.geometry.Offset(w * 0.35f, h * 0.55f))
        drawCircle(color = Color.White, radius = h * 0.38f, center = androidx.compose.ui.geometry.Offset(w * 0.65f, h * 0.5f))
        drawCircle(color = Color.White, radius = h * 0.32f, center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.35f))
        drawRect(
            color = Color.White,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.15f, h * 0.55f),
            size = androidx.compose.ui.geometry.Size(w * 0.7f, h * 0.4f),
        )
    }
}
