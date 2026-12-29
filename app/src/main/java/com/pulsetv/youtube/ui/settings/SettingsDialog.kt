package com.pulsetv.youtube.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.pulsetv.youtube.BuildConfig
import com.pulsetv.youtube.domain.model.PlayerPreferences
import com.pulsetv.youtube.domain.model.QualityPreference
import com.pulsetv.youtube.ui.components.TvActionButton
import com.pulsetv.youtube.ui.theme.PulseColors

@Composable
fun SettingsOverlay(
    isSignedIn: Boolean,
    preferences: PlayerPreferences,
    updateStatusLabel: String,
    onAccountAction: () -> Unit,
    onSelectQuality: (QualityPreference) -> Unit,
    onToggleLivePreview: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstItemFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstItemFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2000000))
            .padding(vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth(0.74f)
                .clip(RoundedCornerShape(26.dp))
                .background(PulseColors.Surface)
                .border(1.dp, PulseColors.GlassBorder, RoundedCornerShape(26.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("PulseYT · Настройки", color = Color.White, style = MaterialTheme.typography.headlineMedium)
                Text("v${BuildConfig.VERSION_NAME}", color = PulseColors.TextMuted, style = MaterialTheme.typography.labelLarge)
            }

            // Google / YouTube account row for personalized Home recommendations
            SettingsChoiceRow(
                label = "Аккаунт YouTube (персональная предложка)",
                selected = isSignedIn,
                trailingText = if (isSignedIn) "Подключён (выйти)" else "Войти",
                onClick = onAccountAction,
                modifier = Modifier.focusRequester(firstItemFocus),
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Максимальное качество видео",
                    color = PulseColors.TextSecondary,
                    style = MaterialTheme.typography.labelLarge,
                )
                QualityPreference.entries.forEach { option ->
                    SettingsChoiceRow(
                        label = option.label,
                        selected = preferences.qualityPreference == option,
                        onClick = { onSelectQuality(option) },
                    )
                }
            }

            SettingsChoiceRow(
                label = "Фоновое превью видео за полками",
                selected = preferences.livePreviewEnabled,
                trailingText = if (preferences.livePreviewEnabled) "Вкл" else "Выкл",
                onClick = { onToggleLivePreview(!preferences.livePreviewEnabled) },
            )

            SettingsChoiceRow(
                label = "Обновления по воздуху (GitHub)",
                selected = false,
                trailingText = updateStatusLabel,
                onClick = onCheckUpdates,
            )

            Spacer(Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvActionButton(
                        text = "Проверить",
                        icon = Icons.Rounded.SystemUpdate,
                        onClick = onCheckUpdates,
                    )
                    TvActionButton(
                        text = "Готово",
                        icon = Icons.Rounded.Close,
                        primary = true,
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) PulseColors.SurfaceElevated else Color(0xFF0C0D12),
            contentColor = PulseColors.TextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (selected) Color(0x66FFFFFF) else PulseColors.GlassBorder),
                shape = shape,
            ),
            focusedBorder = Border.None,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.titleMedium)
            if (trailingText != null) {
                Text(text = trailingText, style = MaterialTheme.typography.labelLarge)
            } else if (selected) {
                Icon(imageVector = Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}
