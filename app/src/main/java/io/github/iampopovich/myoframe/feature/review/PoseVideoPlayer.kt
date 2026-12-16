package io.github.iampopovich.myoframe.feature.review

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.overlay.OverlayRenderer
import io.github.iampopovich.myoframe.overlay.OverlayScene
import io.github.iampopovich.myoframe.ui.theme.MyoframeTheme

/** Playback position of [player], updated every frame (read it in draw lambdas: only a redraw, no recomposition). */
@Composable
fun rememberPlayerPosition(player: Player): State<Long> {
    val position = remember(player) { mutableLongStateOf(player.currentPosition) }
    LaunchedEffect(player) {
        while (true) withFrameNanos { position.longValue = player.currentPosition }
    }
    return position
}

/**
 * Video with the skeleton drawn on top and a full-screen toggle in the corner. The inner box has the
 * video's aspect ratio, so normalized landmark coordinates map straight onto the overlay canvas.
 */
@Composable
fun PoseVideo(
    player: Player,
    scene: OverlayScene,
    position: () -> Long,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = scene.track
    val aspect = if (track.height > 0) track.width.toFloat() / track.height else 9f / 16f
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = true)) {
            AndroidView(
                factory = { ctx ->
                    // Inflated from XML: the surface type (TextureView) can only be set there.
                    (LayoutInflater.from(ctx).inflate(R.layout.pose_player_view, null) as PlayerView).apply {
                        this.player = player
                    }
                },
                // Detaching clears only this view's own surface: the player goes on in the other window.
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
            val renderer = remember(scene) { OverlayRenderer(scene) }
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width.toInt(), size.height.toInt(), position()) }
            }
            // Top end: the PlayerView's own controller sits at the bottom.
            FilledTonalIconButton(onClick = onToggleFullscreen, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Icon(
                    if (fullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    contentDescription = stringResource(if (fullscreen) R.string.player_fullscreen_exit else R.string.player_fullscreen),
                )
            }
        }
    }
}

/** Technique review controls (spec 4.4): slow motion and frame-by-frame steps. */
@Composable
fun PlayerControls(player: Player, modifier: Modifier = Modifier) {
    var speed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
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
}

/**
 * Full-screen video: the same player (position, speed and pause survive) in a window of its own that
 * covers the app bars, with the system bars hidden; a swipe from the edge shows them for a moment.
 * Back or the exit icon leaves. Always dark, like any video player.
 */
@Composable
fun FullscreenPoseVideo(player: Player, scene: OverlayScene, position: () -> Long, onExit: () -> Unit) {
    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            if (window != null) {
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                WindowCompat.getInsetsController(window, view).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose { }
        }
        MyoframeTheme(darkTheme = true) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.scrim) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
                    PoseVideo(player, scene, position, fullscreen = true, onToggleFullscreen = onExit, modifier = Modifier.weight(1f).fillMaxWidth())
                    PlayerControls(player, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** One frame at 30 fps. */
private const val FRAME_MS = 33L
