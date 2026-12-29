package com.pulsetv.youtube.ui.player

import android.app.Activity
import android.view.KeyEvent as AndroidKeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.pulsetv.youtube.domain.model.YtVideo
import com.pulsetv.youtube.domain.model.formatTimeMs
import com.pulsetv.youtube.ui.components.ScreenGutter
import com.pulsetv.youtube.ui.components.TvActionButton
import com.pulsetv.youtube.ui.components.VideoTile
import com.pulsetv.youtube.ui.stage.StagePlayer
import com.pulsetv.youtube.ui.theme.PulseColors
import kotlinx.coroutines.delay

private enum class PlayerSubPanel { NONE, QUALITY, SPEED, RELATED }

private val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

@Composable
fun PlayerScreen(
    player: StagePlayer,
    onSwitchVideo: (YtVideo) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val video = player.video ?: return

    var hudVisible by remember { mutableStateOf(false) }
    var subPanel by remember { mutableStateOf(PlayerSubPanel.NONE) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var seekBadge by remember { mutableStateOf<String?>(null) }

    val rootFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(seekBadge) {
        if (seekBadge != null) {
            delay(950L)
            seekBadge = null
        }
    }

    LaunchedEffect(hudVisible, subPanel, lastInteractionMs, player.isPlaying) {
        if (hudVisible && player.isPlaying && subPanel == PlayerSubPanel.NONE) {
            delay(4_200L)
            hudVisible = false
        }
    }

    LaunchedEffect(hudVisible) {
        if (hudVisible) {
            runCatching { playPauseFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    BackHandler {
        when {
            subPanel != PlayerSubPanel.NONE -> {
                subPanel = PlayerSubPanel.NONE
                lastInteractionMs = System.currentTimeMillis()
            }
            hudVisible -> hudVisible = false
            else -> onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                lastInteractionMs = System.currentTimeMillis()
                val code = keyEvent.nativeKeyEvent.keyCode

                if (code == AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                    player.togglePause()
                    hudVisible = true
                    return@onPreviewKeyEvent true
                }

                if (!hudVisible) {
                    when (code) {
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                            player.seekBy(-10_000L)
                            seekBadge = "−10 сек"
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            player.seekBy(10_000L)
                            seekBadge = "+10 сек"
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            hudVisible = true
                            subPanel = if (player.relatedVideos.isNotEmpty()) PlayerSubPanel.RELATED else PlayerSubPanel.NONE
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                        AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                            hudVisible = true
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        // Quick −10s / +10s seek indicator pill
        seekBadge?.let { badge ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(999.dp))
                    .background(PulseColors.GlassFill)
                    .border(1.dp, PulseColors.GlassBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 28.dp, vertical = 12.dp),
            ) {
                Text(text = badge, color = Color.White, style = MaterialTheme.typography.headlineMedium)
            }
        }

        // Loading / Buffering indicator
        if (player.isLoading && player.error == null && seekBadge == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(999.dp))
                    .background(PulseColors.GlassFill)
                    .border(1.dp, PulseColors.GlassBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 24.dp, vertical = 11.dp),
            ) {
                Text(text = "Загрузка…", color = PulseColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
            }
        }

        // Error overlay
        player.error?.let { err ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD9000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(PulseColors.Surface)
                        .border(1.dp, PulseColors.GlassBorder, RoundedCornerShape(24.dp))
                        .padding(34.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(text = video.title, color = Color.White, style = MaterialTheme.typography.headlineMedium, maxLines = 2)
                    Text(text = err, color = PulseColors.TextSecondary, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvActionButton(text = "Повторить", icon = Icons.Rounded.Refresh, primary = true, onClick = { player.reload() })
                        TvActionButton(text = "Назад", icon = Icons.AutoMirrored.Rounded.ArrowBack, onClick = onBack)
                    }
                }
            }
        }

        // Apple TV+ Minimalist HUD
        AnimatedVisibility(
            visible = hudVisible && player.error == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Info Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                        .padding(horizontal = ScreenGutter, vertical = 28.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = video.title,
                            color = Color.White,
                            style = MaterialTheme.typography.headlineLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = video.channelName,
                            color = PulseColors.TextSecondary,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                        )
                    }

                    if (player.telemetry.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(PulseColors.GlassPillDark)
                                .border(1.dp, PulseColors.GlassBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(text = player.telemetry, color = PulseColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Bottom Timeline + Action Dock + Subpanels
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                        .padding(horizontal = ScreenGutter, vertical = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Subpanel: Quality
                    if (subPanel == PlayerSubPanel.QUALITY && player.tracks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Качество видео", color = PulseColors.TextSecondary, style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(player.tracks, key = { it.id }) { track ->
                                    PlayerPillChip(
                                        label = "${track.label} · ${track.codec}",
                                        selected = player.selectedTrack?.id == track.id,
                                        onClick = {
                                            player.selectTrack(track)
                                            subPanel = PlayerSubPanel.NONE
                                            lastInteractionMs = System.currentTimeMillis()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Subpanel: Playback Speed
                    if (subPanel == PlayerSubPanel.SPEED) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Скорость воспроизведения", color = PulseColors.TextSecondary, style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(SPEED_OPTIONS, key = { it }) { speed ->
                                    val label = if (speed == 1.0f) "1x (обычная)" else "${speed}x"
                                    PlayerPillChip(
                                        label = label,
                                        selected = player.playbackSpeed == speed,
                                        onClick = {
                                            player.setSpeed(speed)
                                            subPanel = PlayerSubPanel.NONE
                                            lastInteractionMs = System.currentTimeMillis()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Subpanel: Related Videos Shelf
                    if (subPanel == PlayerSubPanel.RELATED && player.relatedVideos.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Похожие видео", color = PulseColors.TextSecondary, style = MaterialTheme.typography.labelLarge)
                            LazyRow(
                                contentPadding = PaddingValues(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                items(player.relatedVideos, key = { it.id }) { rel ->
                                    VideoTile(
                                        video = rel,
                                        width = 186.dp,
                                        height = 104.dp,
                                        onClick = {
                                            subPanel = PlayerSubPanel.NONE
                                            hudVisible = false
                                            onSwitchVideo(rel)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Apple TV Timeline Progress Bar
                    if (!video.isLive && player.durationMs > 0L) {
                        val frac = (player.positionMs.toFloat() / player.durationMs.toFloat()).coerceIn(0f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x3DFFFFFF)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac.coerceAtLeast(0.005f))
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(formatTimeMs(player.positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                                Text(formatTimeMs(player.durationMs), color = PulseColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // Primary Control Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvActionButton(
                            text = if (player.isPlaying) "Пауза" else "Смотреть",
                            icon = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            primary = true,
                            onClick = {
                                player.togglePause()
                                lastInteractionMs = System.currentTimeMillis()
                            },
                            modifier = Modifier.focusRequester(playPauseFocus),
                        )

                        if (!video.isLive) {
                            TvActionButton(
                                text = "−10с",
                                icon = Icons.Rounded.Replay10,
                                onClick = {
                                    player.seekBy(-10_000L)
                                    lastInteractionMs = System.currentTimeMillis()
                                },
                            )
                            TvActionButton(
                                text = "+10с",
                                icon = Icons.Rounded.Forward10,
                                onClick = {
                                    player.seekBy(10_000L)
                                    lastInteractionMs = System.currentTimeMillis()
                                },
                            )
                        }

                        if (player.tracks.isNotEmpty()) {
                            TvActionButton(
                                text = player.selectedTrack?.label ?: "Качество",
                                icon = Icons.Rounded.HighQuality,
                                onClick = {
                                    subPanel = if (subPanel == PlayerSubPanel.QUALITY) PlayerSubPanel.NONE else PlayerSubPanel.QUALITY
                                    lastInteractionMs = System.currentTimeMillis()
                                },
                            )
                        }

                        TvActionButton(
                            text = "${player.playbackSpeed}x",
                            icon = Icons.Rounded.Speed,
                            onClick = {
                                subPanel = if (subPanel == PlayerSubPanel.SPEED) PlayerSubPanel.NONE else PlayerSubPanel.SPEED
                                lastInteractionMs = System.currentTimeMillis()
                            },
                        )

                        if (player.relatedVideos.isNotEmpty()) {
                            TvActionButton(
                                text = "Похожие",
                                icon = Icons.Rounded.VideoLibrary,
                                onClick = {
                                    subPanel = if (subPanel == PlayerSubPanel.RELATED) PlayerSubPanel.NONE else PlayerSubPanel.RELATED
                                    lastInteractionMs = System.currentTimeMillis()
                                },
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        TvActionButton(
                            text = "Назад",
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            onClick = onBack,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x3DFFFFFF) else PulseColors.GlassFill,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (selected) Color.White.copy(alpha = 0.65f) else PulseColors.GlassBorder),
                shape = shape,
            ),
            focusedBorder = Border.None,
        ),
    ) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 9.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
