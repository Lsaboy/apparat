package com.omniforge.apparat.feature.video

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Preview for the Trim screen: the video (tap to play the selected range), a strip of frames
 * with the cut-away parts dimmed, and a two-handle slider. Dragging a handle shows that frame.
 */
@OptIn(UnstableApi::class)
@Composable
fun TrimPreview(
    uri: Uri,
    range: ClosedFloatingPointRange<Float>,
    totalSec: Float,
    accentColor: Color,
    onRangeChange: (ClosedFloatingPointRange<Float>) -> Unit
) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    // Leaving the app pauses the preview.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var isPlaying by remember(player) { mutableStateOf(false) }
    var positionSec by remember(player) { mutableFloatStateOf(range.start) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // Show the frame under whichever handle moved.
    var lastRange by remember(player) { mutableStateOf(range) }
    LaunchedEffect(player, range) {
        val moved = if (range.start == lastRange.start && range.endInclusive != lastRange.endInclusive) {
            range.endInclusive
        } else range.start
        lastRange = range
        player.pause()
        player.seekTo((moved * 1000).toLong())
        positionSec = moved
    }

    // While playing, stop at the end handle and go back to the start.
    val currentRange by rememberUpdatedState(range)
    LaunchedEffect(player, isPlaying) {
        while (isPlaying) {
            val pos = player.currentPosition / 1000f
            positionSec = pos
            if (pos >= currentRange.endInclusive) {
                player.pause()
                player.seekTo((currentRange.start * 1000).toLong())
                positionSec = currentRange.start
            }
            delay(40)
        }
    }

    val togglePlay = {
        if (player.isPlaying) {
            player.pause()
        } else {
            val pos = player.currentPosition / 1000f
            if (player.playbackState == Player.STATE_ENDED || pos < range.start || pos >= range.endInclusive - 0.05f) {
                player.seekTo((range.start * 1000).toLong())
            }
            player.play()
        }
    }

    val playDescription = stringResource(if (isPlaying) R.string.trim_pause_preview else R.string.trim_play_selection)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { it.player = player },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize()
            )
            // On top of the video so it gets the taps; PlayerView without a controller ignores them.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = togglePlay)
                    .semantics { contentDescription = playDescription },
                contentAlignment = Alignment.Center
            ) {
                if (!isPlaying) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = togglePlay, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = playDescription,
                    tint = accentColor
                )
            }
            Text(
                text = trimClock(positionSec),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.trim_range_summary, trimClock(range.start), trimClock(range.endInclusive), trimFieldText(range.endInclusive - range.start)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        ThumbnailStrip(
            uri = uri,
            range = range,
            totalSec = totalSec,
            positionSec = positionSec,
            accentColor = accentColor
        )

        val trimRangeDescription = stringResource(R.string.trim_range_desc)
        // The slider keeps its own unrounded position. Fed back the fields' tenth-of-a-second values
        // on every move, a quick drag stopped well short of the finger.
        var sliderRange by remember(totalSec) { mutableStateOf(range) }
        LaunchedEffect(range) {
            if (kotlin.math.abs(sliderRange.start - range.start) > 0.051f ||
                kotlin.math.abs(sliderRange.endInclusive - range.endInclusive) > 0.051f
            ) sliderRange = range
        }
        RangeSlider(
            value = sliderRange,
            onValueChange = {
                sliderRange = it
                onRangeChange(it)
            },
            valueRange = 0f..totalSec,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier.semantics { contentDescription = trimRangeDescription }
        )
    }
}

@Composable
private fun ThumbnailStrip(
    uri: Uri,
    range: ClosedFloatingPointRange<Float>,
    totalSec: Float,
    positionSec: Float,
    accentColor: Color
) {
    val context = LocalContext.current
    val frames = remember(uri, totalSec) { mutableStateListOf<ImageBitmap?>().apply { repeat(TRIM_THUMBNAIL_COUNT) { add(null) } } }
    LaunchedEffect(uri, totalSec) {
        val retriever = withContext(Dispatchers.IO) { openRetriever(context, uri) } ?: return@LaunchedEffect
        try {
            trimThumbnailTimesUs(totalSec).forEachIndexed { i, timeUs ->
                val frame = withContext(Dispatchers.IO) {
                    try {
                        retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, 160, 160)
                    } catch (_: Exception) {
                        null
                    }
                }
                frames[i] = frame?.asImageBitmap()
            }
        } finally {
            withContext(Dispatchers.IO) { try { retriever.release() } catch (_: Exception) {} }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Line the strip up with the slider's track, which starts half a thumb (4 dp) in.
            .padding(horizontal = 2.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            frames.forEach { frame ->
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (frame != null) {
                        Image(
                            bitmap = frame,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (totalSec <= 0f) return@Canvas
            val x0 = size.width * (range.start / totalSec)
            val x1 = size.width * (range.endInclusive / totalSec)
            val dim = Color.Black.copy(alpha = 0.6f)
            drawRect(dim, size = Size(x0, size.height))
            drawRect(dim, topLeft = Offset(x1, 0f), size = Size(size.width - x1, size.height))
            val stroke = 2.dp.toPx()
            drawRect(
                accentColor,
                topLeft = Offset(x0 + stroke / 2, stroke / 2),
                size = Size((x1 - x0 - stroke).coerceAtLeast(0f), size.height - stroke),
                style = Stroke(stroke)
            )
            val px = size.width * (positionSec / totalSec).coerceIn(0f, 1f)
            drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), strokeWidth = stroke)
        }
    }
}

private fun openRetriever(context: Context, uri: Uri): MediaMetadataRetriever? {
    val retriever = MediaMetadataRetriever()
    return try {
        try {
            retriever.setDataSource(context, uri)
        } catch (_: Exception) {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                retriever.setDataSource(pfd.fileDescriptor)
            }
        }
        retriever
    } catch (_: Exception) {
        try { retriever.release() } catch (_: Exception) {}
        null
    }
}
