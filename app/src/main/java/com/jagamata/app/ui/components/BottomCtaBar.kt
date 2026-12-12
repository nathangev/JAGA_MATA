package com.jagamata.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jagamata.app.ui.theme.readableContentOn

/**
 * CTA menempel di bawah layar: x=20 (padding samping), bottom margin 40,
 * tombol 353×56 — mengikuti geometri CTA pada layar desain (y=756 dari 852).
 */
@Composable
fun BottomCtaBar(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.onBackground,
    enabled: Boolean = true,
    contentColor: Color = readableContentOn(containerColor),
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 40.dp),
    ) {
        PrimaryButton(
            text = text,
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            containerColor = containerColor,
            contentColor = contentColor,
            enabled = enabled,
        )
    }
}
