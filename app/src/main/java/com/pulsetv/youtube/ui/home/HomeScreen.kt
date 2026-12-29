package com.pulsetv.youtube.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.pulsetv.youtube.domain.model.YtVideo
import com.pulsetv.youtube.ui.StageRequest
import com.pulsetv.youtube.ui.components.ScreenGutter
import com.pulsetv.youtube.ui.components.Shelf
import com.pulsetv.youtube.ui.components.ShelfStack
import com.pulsetv.youtube.ui.components.StageCaption
import com.pulsetv.youtube.ui.components.StageCaptionView
import com.pulsetv.youtube.ui.components.TileSize
import com.pulsetv.youtube.ui.components.TvActionButton
import com.pulsetv.youtube.ui.components.VideoTile
import com.pulsetv.youtube.ui.components.rememberShelfStackState
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    active: Boolean,
    mayTakeFocus: Boolean,
    isSignedIn: Boolean,
    contentFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    onStage: (StageRequest) -> Unit,
    onTopShelf: (Boolean) -> Unit,
    onVideoSelected: (YtVideo) -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val shelfState = rememberShelfStackState(contentFocusRequester)
    var focusedKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.stageVideo, active) {
        if (active) onStage(StageRequest(state.stageVideo, dim = state.stageVideo == null))
    }

    LaunchedEffect(state.shelves, state.error, mayTakeFocus, active) {
        if (!active || !mayTakeFocus || state.isLoading) return@LaunchedEffect
        val keys = state.shelves.flatMap { s -> s.videos.map { "${s.key}_${it.id}" } }
        if (focusedKey !in keys && !shelfState.leftForNavigation) {
            delay(60L)
            if (state.hasVideos) shelfState.moveTo(0) else runCatching { contentFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = active && shelfState.current > 0) {
        shelfState.moveTo(0)
    }

    val shelves = state.shelves.map { shelf ->
        val tileKeys = shelf.videos.map { "${shelf.key}_${it.id}" }
        Shelf(shelf.key, shelf.title, TileSize.VideoHeight, tileKeys) {
            itemsIndexed(shelf.videos, key = { _, v -> "${shelf.key}_${v.id}" }) { _, video ->
                val tk = "${shelf.key}_${video.id}"
                VideoTile(
                    video = video,
                    modifier = shelfState.tile(shelf.key, tk),
                    onClick = { onVideoSelected(video) },
                    onFocused = {
                        focusedKey = tk
                        viewModel.onVideoFocused(video)
                    },
                )
            }
        }
    }

    LaunchedEffect(shelfState.current, active) {
        if (active) onTopShelf(shelfState.current == 0)
    }

    val video = state.stageVideo
    val caption = video?.let { v ->
        val meta = listOf(v.viewsText, v.publishedText, v.durationText)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        StageCaption(
            key = v.id,
            name = v.title,
            title = v.channelName,
            meta = meta,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.isLoading && !state.hasVideos -> Unit

            state.error != null && !state.hasVideos -> StageMessage(
                title = "Не удалось загрузить Главную",
                text = state.error.orEmpty(),
                primaryLabel = "Повторить",
                onPrimaryClick = { viewModel.refresh() },
                secondaryLabel = if (!isSignedIn) "Войти в Google" else null,
                onSecondaryClick = if (!isSignedIn) onOpenLogin else null,
                contentFocusRequester = contentFocusRequester,
                navFocusRequester = navFocusRequester,
                modifier = Modifier.align(Alignment.BottomStart),
            )

            !state.hasVideos -> StageMessage(
                title = "Предложка пока пуста",
                text = if (isSignedIn) {
                    "Нажмите «Обновить» или воспользуйтесь Поиском."
                } else {
                    "Войдите в свой аккаунт Google / YouTube, чтобы загрузить вашу персональную предложку без Shorts."
                },
                primaryLabel = if (isSignedIn) "Обновить" else "Войти в Google",
                onPrimaryClick = if (isSignedIn) ({ viewModel.refresh() }) else onOpenLogin,
                contentFocusRequester = contentFocusRequester,
                navFocusRequester = navFocusRequester,
                modifier = Modifier.align(Alignment.BottomStart),
            )

            else -> Column(modifier = Modifier.align(Alignment.BottomStart)) {
                StageCaptionView(caption)
                Spacer(Modifier.height(16.dp))
                ShelfStack(
                    shelves = shelves,
                    state = shelfState,
                    navFocusRequester = navFocusRequester,
                )
            }
        }
    }
}

@Composable
internal fun StageMessage(
    title: String,
    text: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    contentFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenGutter, vertical = 64.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = title, color = Color.White, style = MaterialTheme.typography.displayMedium)
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.78f),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.widthIn(max = 580.dp),
        )
        Row(
            modifier = Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvActionButton(
                text = primaryLabel,
                primary = true,
                onClick = onPrimaryClick,
                modifier = Modifier
                    .focusRequester(contentFocusRequester)
                    .focusProperties { up = navFocusRequester },
            )
            if (secondaryLabel != null && onSecondaryClick != null) {
                TvActionButton(
                    text = secondaryLabel,
                    onClick = onSecondaryClick,
                    modifier = Modifier.focusProperties { up = navFocusRequester },
                )
            }
        }
    }
}
