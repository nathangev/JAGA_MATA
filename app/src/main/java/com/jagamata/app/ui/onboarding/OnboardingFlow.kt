package com.jagamata.app.ui.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jagamata.app.R
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.ui.components.BottomCtaBar
import com.jagamata.app.ui.components.KikoExpression
import com.jagamata.app.ui.components.KikoImage
import com.jagamata.app.ui.components.Sparkle
import com.jagamata.app.ui.navigation.ParentSession
import com.jagamata.app.ui.theme.BlueTint
import com.jagamata.app.ui.theme.BlueTintDeep
import com.jagamata.app.ui.theme.Coral
import com.jagamata.app.ui.theme.Lavender
import com.jagamata.app.ui.theme.Mint
import com.jagamata.app.ui.theme.Primary
import com.jagamata.app.ui.theme.Sunny
import kotlinx.coroutines.launch

/*
 * Onboarding 3 langkah (desain 01a/01b/01c) — 393x852, 1px = 1dp.
 * Hero card (20, 158.5) 353x360 r24 gradient BlueTint -> BlueTintDeep,
 * CTA y=756 h56 r28 MaterialTheme.colorScheme.onBackground via [BottomCtaBar], dots y=728.
 * Kiko dirender dari aset PNG desain ([KikoImage]); hero card di-clip
 * agar maskot tidak meluber dari kartu.
 */

// ------------------------------------------------------------ Dekorasi

@Composable
internal fun Cloud(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val p =
            Path().apply {
                moveTo(16.71f, 38.222f)
                cubicTo(7.161f, 38.222f, 0f, 32.25f, 0f, 23.889f)
                cubicTo(0f, 16.125f, 5.968f, 10.75f, 13.129f, 10.75f)
                cubicTo(15.516f, 3.583f, 22.081f, 0f, 29.839f, 0f)
                cubicTo(39.387f, 0f, 46.548f, 6.569f, 47.742f, 14.333f)
                cubicTo(49.532f, 13.139f, 51.919f, 12.542f, 54.306f, 12.542f)
                cubicTo(62.065f, 12.542f, 69.226f, 18.514f, 69.226f, 25.681f)
                cubicTo(69.226f, 32.847f, 63.258f, 38.222f, 54.903f, 38.222f)
                lineTo(16.71f, 38.222f)
                close()
            }
        scale(size.width / 69.226f, size.height / 38.222f, pivot = Offset.Zero) {
            drawPath(p, Color.White)
        }
    }
}

/** Gelembung ucapan putih r16 + ekor — teks bodySmall 15 tengah. */
@Composable
internal fun SpeechBubble(
    text: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.width(305.dp)) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        val bubbleFill = MaterialTheme.colorScheme.surface
        Canvas(modifier = Modifier.size(18.dp, 13.dp).align(Alignment.CenterHorizontally)) {
            val p =
                Path().apply {
                    moveTo(0f, 0f)
                    lineTo(18f, 0f)
                    cubicTo(13f, 3f, 10f, 8f, 8f, 12.5f)
                    cubicTo(7.8f, 13f, 7.1f, 13f, 7f, 12.5f)
                    cubicTo(6.4f, 8f, 4.5f, 3f, 0f, 0f)
                    close()
                }
            drawPath(p, bubbleFill)
        }
    }
}

// ------------------------------------------------------------- Onboarding

/**
 * Alur onboarding (T1 + T2):
 * 0-2 intro → 3 pilih usia ([AgeSelectScreen]) → 4 buat PIN orang Tua (WAJIB).
 * Skip pada halaman intro hanya melompat ke langkah usia — PIN tidak bisa dilewati.
 * Selesai = PIN tersimpan + [SettingsRepository.setOnboardingDone].
 */
@Composable
fun OnboardingFlow(onDone: () -> Unit) {
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val settingsRepo = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    // M23: teks jarak onboarding diformat dari ambang aktif (default 30 cm).
    val closeCm by settingsRepo.closeThresholdCm.collectAsState(initial = SettingsRepository.DEFAULT_CLOSE_CM)

    // Re-entry saat setup belum lengkap (mis. hanya kalibrasi yang kurang):
    // PIN sudah ada → langsung tutup onboarding; sisanya dijalur IZIN → KALIBRASI.
    // Dilewati untuk capture debug (--es screen) yang men-set ParentSession.unlocked
    // agar halaman onboarding tetap tampil apa adanya.
    LaunchedEffect(Unit) {
        if (!ParentSession.unlocked && settingsRepo.hasParentPin()) {
            settingsRepo.setOnboardingDone(true)
            onDone()
        }
    }

    when (pageIndex) {
        0 -> OnboardingPage1(onNext = { pageIndex = 1 }, onSkip = { pageIndex = 3 })
        1 -> OnboardingPage2(onNext = { pageIndex = 2 }, onSkip = { pageIndex = 3 })
        2 -> OnboardingPage3(onNext = { pageIndex = 3 }, onSkip = { pageIndex = 3 }, closeCm = closeCm)
        3 ->
            AgeSelectScreen(
                onSelect = { bucket ->
                    scope.launch { settingsRepo.setChildAge(ageForBucket(bucket)) }
                },
                onNext = { pageIndex = 4 },
                onSkip = { pageIndex = 4 },
            )
        else ->
            CreatePinStep(
                onCreated = { newPin ->
                    scope.launch {
                        settingsRepo.setParentPin(newPin)
                        settingsRepo.setOnboardingDone(true)
                        onDone()
                    }
                },
            )
    }
}

/** Bucket usia [AgeSelectScreen] → usia representatif untuk [SettingsRepository.setChildAge]. */
private fun ageForBucket(bucket: String): Int =
    when (bucket) {
        "5-7" -> 6
        "8-12" -> 9
        "13+" -> 13
        else -> 8
    }

/**
 * Langkah wajib "Buat PIN Orang Tua (4 digit)" (T1) — halaman terakhir onboarding,
 * tidak punya tombol Lewati. Menolak PIN lemah ("1234") dan non-digit ASCII.
 */
@Composable
private fun CreatePinStep(onCreated: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val errLength = stringResource(R.string.pin_error_length)
    val errMismatch = stringResource(R.string.pin_error_mismatch)
    val errWeak = stringResource(R.string.pin_error_weak)

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        KikoImage(
            expression = KikoExpression.NETRAL,
            modifier = Modifier.size(96.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.pin_create_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.pin_create_desc),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        PinField(
            value = pin,
            label = stringResource(R.string.pin_create_field),
            onValueChange = {
                if (it.length <= 4 && it.all { c -> c in '0'..'9' }) {
                    pin = it
                    errorMessage = null
                }
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
        PinField(
            value = confirmPin,
            label = stringResource(R.string.pin_create_confirm),
            onValueChange = {
                if (it.length <= 4 && it.all { c -> c in '0'..'9' }) {
                    confirmPin = it
                    errorMessage = null
                }
            },
        )
        if (errorMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMessage.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Coral,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        BottomCtaBar(
            text = stringResource(R.string.pin_create_cta),
            onClick = {
                when {
                    pin.length != 4 || confirmPin.length != 4 -> errorMessage = errLength
                    pin != confirmPin -> errorMessage = errMismatch
                    pin == WEAK_ONBOARDING_PIN -> errorMessage = errWeak
                    else -> onCreated(pin)
                }
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun PinField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** PIN yang terlalu mudah ditebak — ditolak saat pembuatan PIN pertama. */
private const val WEAK_ONBOARDING_PIN = "1234"

@Composable
private fun OnboardingScaffold(
    activeDot: Int,
    title: String,
    desc: String,
    ctaText: String,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    hero: @Composable BoxScope.() -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top row: Sparkle + Skip
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Sparkle(modifier = Modifier.size(16.dp), color = Sunny)
            Text(
                text = stringResource(R.string.ob_skip),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onSkip),
            )
        }

        // Hero card — fully responsive, centered horizontally
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .heightIn(min = 280.dp, max = 350.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        brush = Brush.verticalGradient(listOf(BlueTint, BlueTintDeep)),
                        shape = RoundedCornerShape(24.dp),
                    ),
            content = hero,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Title and Description — centered on any screen width
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Dots Indicator — centered
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            repeat(3) { i ->
                Box(
                    modifier =
                        Modifier
                            .size(width = if (i == activeDot) 24.dp else 8.dp, height = 8.dp)
                            .background(
                                color = if (i == activeDot) Primary else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(4.dp),
                            ),
                )
            }
        }

        // Bottom CTA button
        BottomCtaBar(
            text = ctaText,
            onClick = onNext,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}

// ------------------------------------------------------------- Halaman 01a

@Composable
private fun OnboardingPage1(
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    OnboardingScaffold(
        activeDot = 0,
        title = stringResource(R.string.ob1_title),
        desc = stringResource(R.string.ob1_desc),
        ctaText = stringResource(R.string.ob_next),
        onNext = onNext,
        onSkip = onSkip,
    ) {
        SpeechBubble(
            text = stringResource(R.string.ob1_bubble),
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp, start = 16.dp, end = 16.dp),
        )
        KikoImage(
            expression = KikoExpression.SENANG,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .size(200.dp, 210.dp),
        )
        Sparkle(modifier = Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 110.dp).size(18.dp), color = Color.White)
        Sparkle(modifier = Modifier.align(Alignment.TopEnd).padding(end = 24.dp, top = 100.dp).size(14.dp), color = Color.White)
        Sparkle(modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 40.dp).size(12.dp), color = Color.White)
        Cloud(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp).size(60.dp, 34.dp))
    }
}

// ------------------------------------------------------------- Halaman 01b

@Composable
private fun OnboardingPage2(
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    OnboardingScaffold(
        activeDot = 1,
        title = stringResource(R.string.ob2_title),
        desc = stringResource(R.string.ob2_desc),
        ctaText = stringResource(R.string.ob_next),
        onNext = onNext,
        onSkip = onSkip,
    ) {
        KikoImage(
            expression = KikoExpression.SENANG,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
                    .size(136.dp, 144.dp),
        )
        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .height(140.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatCard(
                modifier = Modifier.weight(1f),
                icon = {
                    Icon(
                        Icons.Filled.Schedule,
                        null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp),
                    )
                },
                iconColor = Sunny,
                value = stringResource(R.string.ob2_value_1),
                label = stringResource(R.string.ob2_label_1),
            )
            StatCard(
                modifier = Modifier.weight(1f),
                icon = {
                    Icon(
                        Icons.Filled.Visibility,
                        null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp),
                    )
                },
                iconColor = Mint,
                value = stringResource(R.string.ob2_value_2),
                label = stringResource(R.string.ob2_label_2),
            )
            StatCard(
                modifier = Modifier.weight(1f),
                icon = { Icon(Icons.Filled.Pause, null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp)) },
                iconColor = Lavender,
                value = stringResource(R.string.ob2_value_3),
                label = stringResource(R.string.ob2_label_3),
            )
        }
        Cloud(Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 20.dp).size(50.dp, 28.dp))
        Sparkle(modifier = Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 24.dp).size(14.dp), color = Sunny)
    }
}

@Composable
private fun StatCard(
    iconColor: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier
                .height(140.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .padding(top = 10.dp, start = 4.dp, end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .size(36.dp)
                    .background(iconColor, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
            content = { icon() },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// ------------------------------------------------------------- Halaman 01c

@Composable
private fun OnboardingPage3(
    onNext: () -> Unit,
    onSkip: () -> Unit,
    closeCm: Float = SettingsRepository.DEFAULT_CLOSE_CM,
) {
    OnboardingScaffold(
        activeDot = 2,
        title = stringResource(R.string.ob3_title, closeCm.toInt()),
        desc = stringResource(R.string.ob3_desc, closeCm.toInt()),
        ctaText = stringResource(R.string.ob_start),
        onNext = onNext,
        onSkip = onSkip,
    ) {
        KikoImage(
            expression = KikoExpression.SENANG_KACAMATA,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp)
                    .size(175.dp, 185.dp),
        )
        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .height(52.dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(26.dp))
                    .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(36.dp).background(Mint, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Straighten,
                    null,
                    tint = MaterialTheme.colorScheme.onSecondary,
                    modifier = Modifier.size(20.dp).rotate(-45f),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.cm_value, closeCm),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.ob3_badge_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Cloud(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp).size(54.dp, 30.dp))
        Sparkle(modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 30.dp).size(14.dp), color = Sunny)
    }
}
