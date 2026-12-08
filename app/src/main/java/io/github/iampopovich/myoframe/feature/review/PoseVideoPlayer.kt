package io.github.iampopovich.myoframe.feature.review

import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import io.github.iampopovich.myoframe.overlay.OverlayRenderer
import io.github.iampopovich.myoframe.overlay.OverlayScene
import io.github.iampopovich.myoframe.pose.analysis.FeatureFrame
import io.github.iampopovich.myoframe.pose.analysis.Hold
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import io.github.iampopovich.myoframe.R
import androidx.media3.ui.PlayerView
import io.github.iampopovich.myoframe.pose.analysis.BlazePose
import io.github.iampopovich.myoframe.pose.analysis.PoseFrame
import io.github.iampopovich.myoframe.pose.analysis.PoseTrack

private val BoneColor = Color(0xFF7CF5C4)
private const val MIN_VISIBILITY = 0.5f

/**
 * Video with the skeleton drawn on top. The box has the video's aspect ratio, so normalized
 * landmark coordinates map straight onto the overlay canvas.
 */
@Composable
fun PoseVideoPlayer(
    uri: Uri,
    scene: OverlayScene,
    seekToMs: Long,
    modifier: Modifier = Modifier,
    features: List<FeatureFrame> = emptyList(),
    holds: List<Hold> = emptyList(),
) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = ExoPlayer.REPEAT_MODE_ALL
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(seekToMs) { if (seekToMs >= 0) player.seekTo(seekToMs) }

    var positionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) withFrameNanos { positionMs = player.currentPosition }
    }

    val track = scene.track
    val aspect = if (track.height > 0) track.width.toFloat() / track.height else 9f / 16f
    var speed by remember(player) { mutableFloatStateOf(1f) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = true)) {
            AndroidView(
                factory = { ctx ->
                    // Inflated from XML: the surface type can only be set there.
                    (LayoutInflater.from(ctx).inflate(R.layout.pose_player_view, null) as PlayerView).apply {
                        this.player = player
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            val renderer = remember(scene) { OverlayRenderer(scene) }
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width.toInt(), size.height.toInt(), positionMs) }
            }
        }
    }
    // Technique review controls (spec 4.4): slow motion and frame-by-frame steps.
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { player.pause(); player.seekTo((player.currentPosition - FRAME_MS).coerceAtLeast(0)) }) {
            Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.player_frame_back))
        }
        listOf(0.25f, 0.5f, 1f).forEach { s ->
            FilterChip(
                selected = speed == s,
                onClick = { speed = s; player.setPlaybackSpeed(s) },
                label = { Text(if (s == 1f) "1×" else "$s×") },
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        IconButton(onClick = { player.pause(); player.seekTo(player.currentPosition + FRAME_MS) }) {
            Icon(Icons.Outlined.SkipNext, stringResource(R.string.player_frame_forward))
        }
    }
    if (features.isNotEmpty()) {
        AngleChart(features, holds, positionMs, onSeek = { player.seekTo(it) }, modifier = Modifier.fillMaxWidth())
    }
    }
}

/** One frame at 30 fps. */
private const val FRAME_MS = 33L

