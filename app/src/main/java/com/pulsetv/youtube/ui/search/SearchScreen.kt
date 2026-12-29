package com.pulsetv.youtube.ui.search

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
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
import com.pulsetv.youtube.ui.theme.PulseColors

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    active: Boolean,
    contentFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    onStage: (StageRequest) -> Unit,
    onVideoSelected: (YtVideo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var fieldFocused by remember { mutableStateOf(false) }

    val shelfFocusRequester = remember { FocusRequester() }
    val shelfState = rememberShelfStackState(shelfFocusRequester)

    LaunchedEffect(state.focusedVideo, active) {
        if (active) onStage(StageRequest(state.focusedVideo, dim = state.focusedVideo == null))
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Glass Search Input Bar tucked cleanly below TopNavBar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = 86.dp, start = ScreenGutter, end = ScreenGutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (fieldFocused) PulseColors.SurfaceFocused else PulseColors.GlassFill)
                    .border(
                        width = if (fieldFocused) 2.dp else 1.dp,
                        color = if (fieldFocused) Color.White else PulseColors.GlassBorder,
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (fieldFocused) Color.White else PulseColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (state.query.isEmpty()) {
                        Text(
                            text = "Поиск видео YouTube (без Shorts)…",
                            color = PulseColors.TextMuted,
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChanged,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(color = Color.White),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(contentFocusRequester)
                            .focusProperties {
                                up = navFocusRequester
                                if (state.results.isNotEmpty()) down = shelfFocusRequester
                            }
                            .onFocusChanged { fieldFocused = it.isFocused },
                    )
                }
            }

            if (state.query.isNotEmpty()) {
                TvActionButton(
                    text = "Очистить",
                    icon = Icons.Rounded.Close,
                    onClick = { viewModel.clearQuery() },
                    modifier = Modifier.focusProperties { up = navFocusRequester },
                )
            }
        }

        // Bottom content-first results shelf matching Home exactly
        when {
            state.isSearching -> Text(
                text = "Ищем видео…",
                color = PulseColors.TextSecondary,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = ScreenGutter, vertical = 64.dp),
            )

            state.error != null -> Text(
                text = state.error.orEmpty(),
                color = PulseColors.LiveCrimson,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = ScreenGutter, vertical = 64.dp),
            )

            state.results.isNotEmpty() -> {
                val shelf = Shelf(
                    key = "search_results",
                    title = "Результаты · ${state.results.size}",
                    rowHeight = TileSize.VideoHeight,
                    keys = state.results.map { "sr_${it.id}" },
                ) {
                    itemsIndexed(state.results, key = { _, v -> "sr_${v.id}" }) { _, video ->
                        VideoTile(
                            video = video,
                            modifier = shelfState.tile("search_results", "sr_${video.id}"),
                            onClick = { onVideoSelected(video) },
                            onFocused = { viewModel.onVideoFocused(video) },
                        )
                    }
                }

                val caption = state.focusedVideo?.let { v ->
                    StageCaption(
                        key = v.id,
                        name = v.title,
                        title = v.channelName,
                        meta = listOf(v.viewsText, v.publishedText, v.durationText)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                    )
                }

                Column(modifier = Modifier.align(Alignment.BottomStart)) {
                    StageCaptionView(caption)
                    Spacer(Modifier.height(14.dp))
                    ShelfStack(
                        shelves = listOf(shelf),
                        state = shelfState,
                        navFocusRequester = contentFocusRequester,
                    )
                }
            }
        }
    }
}
