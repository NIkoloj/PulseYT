package com.pulsetv.youtube.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.pulsetv.youtube.ui.theme.PulseColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

val ScreenGutter = 48.dp
private val NextShelfPeek = 40.dp
private val ShelfTitleHeight = 26.dp
private val RowPadding = 14.dp

@Immutable
data class StageCaption(
    val key: String,
    val name: String,
    val title: String = "",
    val meta: String = "",
)

@Composable
fun StageCaptionView(caption: StageCaption?, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = caption,
        contentKey = { it?.key },
        transitionSpec = {
            (fadeIn(tween(320, delayMillis = 90)) + slideInVertically(tween(420, delayMillis = 60)) { it / 14 }) togetherWith
                fadeOut(tween(120))
        },
        label = "caption",
        modifier = modifier,
    ) { target ->
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenGutter),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (target == null) return@Column
            Text(
                text = target.name,
                color = Color.White,
                style = MaterialTheme.typography.displayMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 680.dp),
            )
            if (target.title.isNotEmpty()) {
                Text(
                    text = target.title,
                    color = Color.White.copy(alpha = 0.88f),
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (target.meta.isNotBlank()) {
                Text(
                    text = target.meta,
                    color = Color.White.copy(alpha = 0.70f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

class Shelf(
    val key: String,
    val title: String,
    val rowHeight: Dp,
    val keys: List<String>,
    val content: LazyListScope.() -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
private class SecondSlotSpec(private val leadingPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - leadingPx
}

@Stable
class ShelfStackState(
    private val scope: CoroutineScope,
    private val contentFocusRequester: FocusRequester,
) {
    var current by mutableIntStateOf(0)
        internal set
    var leftForNavigation by mutableStateOf(false)
        internal set
    internal var shelves: List<Shelf> by mutableStateOf(emptyList())
    private val lastTile = mutableStateMapOf<String, String>()
    private val requesters = HashMap<String, FocusRequester>()
    private val rows = HashMap<String, LazyListState>()
    private var moveJob: Job? = null

    internal fun row(shelfKey: String) = rows.getOrPut(shelfKey) { LazyListState() }

    private fun target(shelf: Shelf): String? =
        lastTile[shelf.key]?.takeIf { it in shelf.keys } ?: shelf.keys.firstOrNull()

    private fun requester(shelfKey: String, tileKey: String) =
        requesters.getOrPut("$shelfKey|$tileKey") { FocusRequester() }

    fun tile(shelfKey: String, tileKey: String): Modifier {
        val shelf = shelves.getOrNull(current)
        val isEntry = shelf != null && shelf.key == shelfKey && target(shelf) == tileKey
        return Modifier
            .focusRequester(requester(shelfKey, tileKey))
            .then(if (isEntry) Modifier.focusRequester(contentFocusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused) {
                    lastTile[shelfKey] = tileKey
                    leftForNavigation = false
                    val row = shelves.indexOfFirst { s -> s.key == shelfKey }
                    if (row >= 0) current = row
                }
            }
    }

    fun moveTo(index: Int, tileKey: String? = null) {
        current = index
        if (tileKey != null) shelves.getOrNull(index)?.let { lastTile[it.key] = tileKey }
        moveJob?.cancel()
        moveJob = scope.launch {
            repeat(30) { attempt ->
                val shelf = shelves.getOrNull(index)
                val key = shelf?.let(::target)
                if (key != null &&
                    runCatching { requester(shelf.key, key).requestFocus() }.getOrDefault(false)
                ) {
                    return@launch
                }
                if (attempt == 1 && key != null) {
                    row(shelf.key).scrollToItem((shelf.keys.indexOf(key) - 1).coerceAtLeast(0))
                }
                withFrameNanos { }
            }
        }
    }
}

@Composable
fun rememberShelfStackState(contentFocusRequester: FocusRequester): ShelfStackState {
    val scope = rememberCoroutineScope()
    return remember { ShelfStackState(scope, contentFocusRequester) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfStack(
    shelves: List<Shelf>,
    state: ShelfStackState,
    navFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    leading: Dp = ScreenGutter + TileSize.VideoWidth + TileSize.Gap,
) {
    if (shelves.isEmpty()) return
    state.shelves = shelves
    val index = state.current.coerceIn(0, shelves.lastIndex)
    val leadingPx = with(LocalDensity.current) { leading.toPx() }
    val rowSpec = remember(leadingPx) { SecondSlotSpec(leadingPx) }
    val heights = shelves.map { ShelfTitleHeight + it.rowHeight + RowPadding * 2 }
    val viewport = heights[index] + NextShelfPeek

    LaunchedEffect(shelves.size) {
        if (state.current != index) state.current = index
    }
    val shift by animateDpAsState(
        targetValue = heights.take(index).fold(0.dp) { sum, h -> sum + h },
        animationSpec = tween(380),
        label = "shelfShift",
    )

    CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(viewport)
                .clipToBounds()
                .onPreviewKeyEvent { event ->
                    val step = when (event.key) {
                        Key.DirectionDown -> 1
                        Key.DirectionUp -> -1
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        val target = index + step
                        when {
                            target < 0 -> {
                                state.leftForNavigation = true
                                runCatching { navFocusRequester.requestFocus() }
                            }
                            target <= shelves.lastIndex -> state.moveTo(target)
                        }
                    }
                    true
                }
                .focusGroup(),
        ) {
            Column(
                modifier = Modifier
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .offset { IntOffset(0, -shift.roundToPx()) },
            ) {
                shelves.forEachIndexed { row, shelf ->
                    key(shelf.key) {
                        ShelfRow(
                            shelf = shelf,
                            current = row == index,
                            listState = state.row(shelf.key),
                            modifier = Modifier.height(heights[row]),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfRow(
    shelf: Shelf,
    current: Boolean,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = shelf.title,
            color = if (current) Color.White else PulseColors.TextSecondary,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(ShelfTitleHeight).padding(horizontal = ScreenGutter),
        )
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = RowPadding),
            horizontalArrangement = Arrangement.spacedBy(TileSize.Gap),
            modifier = Modifier
                .fillMaxWidth()
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Left ||
                            requestedFocusDirection == FocusDirection.Right
                        ) {
                            cancelFocusChange()
                        }
                    }
                }
                .focusGroup(),
            content = shelf.content,
        )
    }
}
