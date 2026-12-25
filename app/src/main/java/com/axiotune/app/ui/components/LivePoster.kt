package com.axiotune.app.ui.components

import android.content.Context
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * Displays the high-res static album cover and smoothly fades in the Apple Music
 * animated live poster MP4 (muted, looping) when available from `/api/live-poster`.
 */
@Composable
fun LivePosterSurface(
    coverUrl: String,
    livePosterUrl: String,
    contentDescription: String,
    isPlaying: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var firstFrameReady by remember(livePosterUrl) { mutableStateOf(false) }
    var videoFailed by remember(livePosterUrl) { mutableStateOf(false) }
    val showVideo = enabled && livePosterUrl.isNotBlank() && !videoFailed

    Box(modifier = modifier) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(coverUrl)
                .size(1200, 1200)
                .crossfade(false)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize()
        )

        if (showVideo) {
            val videoAlpha by animateFloatAsState(
                targetValue = if (firstFrameReady) 1f else 0f,
                animationSpec = tween(420),
                label = "livePosterAlpha"
            )
            LivePosterVideo(
                context = context,
                mp4Url = livePosterUrl,
                isPlaying = isPlaying,
                onFirstFrame = { firstFrameReady = true },
                onError = { videoFailed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = videoAlpha }
            )
        }
    }
}

@Composable
private fun LivePosterVideo(
    context: Context,
    mp4Url: String,
    isPlaying: Boolean,
    onFirstFrame: () -> Unit,
    onError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> isResumed
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val exo = remember(mp4Url) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ALL
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    onFirstFrame()
                }

                override fun onPlayerError(error: PlaybackException) {
                    onError()
                }
            })
            setMediaItem(MediaItem.fromUri(mp4Url))
            prepare()
            playWhenReady = isPlaying && isResumed
        }
    }

    LaunchedEffect(exo, isPlaying, isResumed) {
        exo.playWhenReady = isPlaying && isResumed
    }

    DisposableEffect(exo) {
        onDispose {
            runCatching { exo.release() }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                tag = exo
                exo.setVideoTextureView(this)
            }
        },
        update = { view ->
            if (view.tag !== exo) {
                view.tag = exo
                exo.setVideoTextureView(view)
            }
        }
    )
}
