package com.pulsetv.youtube.ui.stage

import android.view.SurfaceView
import android.view.ViewGroup
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.pulsetv.youtube.domain.model.YtVideo
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun Stage(
    player: StagePlayer,
    artwork: YtVideo?,
    modifier: Modifier = Modifier,
) {
    val showVideo = player.frameVisible &&
        artwork != null &&
        player.video?.id == artwork.id
    val artAlpha by animateFloatAsState(
        targetValue = if (showVideo) 0f else 1f,
        animationSpec = if (showVideo) tween(700) else snap(),
        label = "artwork",
    )

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    isFocusable = false
                    player.attach(this)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = artAlpha }
                .background(Color.Black),
        ) {
            val context = LocalContext.current
            var shown by remember { mutableStateOf(artwork) }
            LaunchedEffect(artwork?.id) {
                if (artwork != null && shown != null) {
                    val request = ImageRequest.Builder(context).data(artwork.heroThumbnailUrl()).build()
                    withTimeoutOrNull(1_500L) { SingletonImageLoader.get(context).execute(request) }
                }
                shown = artwork
            }
            Crossfade(
                targetState = shown,
                animationSpec = tween(450),
                label = "artworkSwitch",
            ) { target ->
                if (target != null) {
                    val url = remember(target.id) { target.heroThumbnailUrl() }
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
fun StageShade(visible: Boolean, dim: Boolean, modifier: Modifier = Modifier) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(600), label = "shade")
    val dimAlpha by animateFloatAsState(if (visible && dim) 0.74f else 0f, tween(450), label = "dim")
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                if (dimAlpha > 0f) drawRect(Color.Black, alpha = dimAlpha)
                if (alpha > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.34f),
                            0.20f to Color.Transparent,
                            0.38f to Color.Transparent,
                            0.68f to Color.Black.copy(alpha = 0.65f),
                            1f to Color.Black.copy(alpha = 0.94f),
                        ),
                        alpha = alpha,
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.58f),
                            0.55f to Color.Transparent,
                        ),
                        alpha = alpha,
                    )
                }
            },
    )
}
