package io.github.iampopovich.myoframe.feature.review

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import android.content.Intent
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import io.github.iampopovich.myoframe.catalog.ui.CatalogLabels
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.overlay.ExportFormat
import io.github.iampopovich.myoframe.overlay.OverlayExporter
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import io.github.iampopovich.myoframe.overlay.OverlayScene
import io.github.iampopovich.myoframe.pose.analysis.Angle
import io.github.iampopovich.myoframe.pose.analysis.Hold
import io.github.iampopovich.myoframe.pose.analysis.Side
import java.io.File
import java.util.Locale

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun ReviewRoute(pickOnStart: Boolean = false, modifier: Modifier = Modifier, viewModel: ReviewViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val export by viewModel.exportState.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let(viewModel::onVideoPicked)
    }
    // "+ -> Video for analysis": the picker opens once on arrival, not again after rotation.
    var picked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (pickOnStart && !picked) {
            picked = true
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }
    }
    ReviewScreen(
        state = state,
        onPickVideo = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
        onExportPose = viewModel::exportPose,
        onSelectRepSpec = viewModel::selectRepSpec,
        onReanalyze = viewModel::reanalyze,
        onCancelAnalysis = viewModel::cancelAnalysis,
        export = export,
        onExportVideo = viewModel::exportVideo,
        onCancelExport = viewModel::cancelExport,
        onDismissExport = viewModel::dismissExport,
        modifier = modifier,
    )
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun ReviewScreen(
    state: ReviewUiState,
    onPickVideo: () -> Unit,
    onExportPose: () -> Unit,
    onSelectRepSpec: (String?) -> Unit = {},
    onReanalyze: () -> Unit = {},
    onCancelAnalysis: () -> Unit = {},
    export: OverlayExporter.State = OverlayExporter.State.Idle,
    onExportVideo: (OverlayScene, ExportFormat) -> Unit = { _, _ -> },
    onCancelExport: () -> Unit = {},
    onDismissExport: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    when (state) {
        ReviewUiState.Empty -> Centered(modifier) {
            Text(stringResource(R.string.review_placeholder), textAlign = TextAlign.Center)
            Button(onClick = onPickVideo) { Text(stringResource(R.string.review_pick_video)) }
        }
        is ReviewUiState.Analyzing -> Centered(modifier) {
            Text(stringResource(R.string.review_analyzing, (state.progress * 100).toInt()))
            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCancelAnalysis) { Text(stringResource(R.string.review_cancel_analysis)) }
                // Picking another video replaces the running analysis (unique work, REPLACE).
                OutlinedButton(onClick = onPickVideo) { Text(stringResource(R.string.review_pick_other)) }
            }
        }
        is ReviewUiState.Failed -> Centered(modifier) {
            Text(stringResource(R.string.review_failed, state.message), textAlign = TextAlign.Center)
            Button(onClick = onPickVideo) { Text(stringResource(R.string.review_pick_video)) }
        }
        is ReviewUiState.Ready -> ReadyContent(state, onPickVideo, onExportPose, onSelectRepSpec, onReanalyze, export, onExportVideo, onCancelExport, onDismissExport, modifier)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ReadyContent(
    state: ReviewUiState.Ready,
    onPickVideo: () -> Unit,
    onExportPose: () -> Unit,
    onSelectRepSpec: (String?) -> Unit,
    onReanalyze: () -> Unit,
    export: OverlayExporter.State,
    onExportVideo: (OverlayScene, ExportFormat) -> Unit,
    onCancelExport: () -> Unit,
    onDismissExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Seek requests from the hold list; the player reacts to every new value.
    val seekTo = remember(state.videoUri) { mutableLongStateOf(-1L) }
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val lang = catalogLanguage()
    val behind = stringResource(R.string.overlay_behind)
    val rep = stringResource(R.string.overlay_rep)
    val scene = remember(state.analysis, state.technique, state.exercises, lang) {
        OverlayScene(
            track = state.analysis.smoothed,
            technique = state.technique,
            exercises = state.exercises,
            exerciseName = { it.name[lang] },
            muscleName = { resources.getString(CatalogLabels.muscle(it)) },
            behindLabel = behind,
            repLabel = rep,
        )
    }
    // One layout for both orientations: video and details side by side when the screen is wider
    // than tall, stacked otherwise. Both halves get equal space, the video keeps its aspect ratio.
    BoxWithConstraints(modifier.fillMaxSize().padding(8.dp)) {
        val wide = maxWidth > maxHeight
        val player = @Composable { m: Modifier ->
            PoseVideoPlayer(
                uri = state.videoUri,
                scene = scene,
                seekToMs = seekTo.longValue,
                modifier = m,
                features = state.analysis.features,
                holds = state.analysis.holds,
            )
        }
        val details = @Composable { m: Modifier ->
            Column(m) {
                ExportBar(export, onExport = { onExportVideo(scene, it) }, onCancelExport, onDismissExport)
                AnalysisDetails(state, onSeek = { seekTo.longValue = it }, onPickVideo, onExportPose, onSelectRepSpec, onReanalyze, Modifier.weight(1f).fillMaxWidth())
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                player(Modifier.weight(1f).fillMaxHeight())
                details(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                player(Modifier.weight(1.6f).fillMaxWidth())
                details(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AnalysisDetails(
    state: ReviewUiState.Ready,
    onSeek: (Long) -> Unit,
    onPickVideo: () -> Unit,
    onExportPose: () -> Unit,
    onSelectRepSpec: (String?) -> Unit,
    onReanalyze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val analysis = state.analysis
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            pluralStringResource(
                R.plurals.review_summary,
                analysis.raw.frames.size,
                analysis.raw.frames.size,
                analysis.raw.fps,
                analysis.detectionRate * 100,
                state.elapsedMs / 1000f,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item {
                Text(stringResource(R.string.technique_title), style = MaterialTheme.typography.titleMedium)
                RepSpecChooser(state, onSelectRepSpec)
                FpsHint(state, onReanalyze)
            }
            items(state.technique, key = { it.spec.exercise }) { TechniqueCard(it, state, onSeek) }
            if (state.technique.isEmpty()) item { Text(stringResource(R.string.technique_none), style = MaterialTheme.typography.bodySmall) }
            item { Text(stringResource(R.string.review_holds_title, analysis.holds.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            itemsIndexed(analysis.holds) { i, hold ->
                HoldRow(i + 1, hold, onClick = { onSeek(hold.startMs) })
                HorizontalDivider()
            }
        }
        state.exportedPath?.let {
            Text(
                stringResource(R.string.review_exported, File(it).name),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onPickVideo, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.review_pick_other), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Developer action in a menu: its label is long in some languages and needs no button of its own.
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.menu_more)) }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.review_export_pose)) }, onClick = { menu = false; onExportPose() })
                }
            }
        }
    }
}

@Composable
private fun HoldRow(number: Int, hold: Hold, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val side = when (hold.side) {
        Side.LEFT -> stringResource(R.string.side_left)
        Side.RIGHT -> stringResource(R.string.side_right)
        null -> stringResource(R.string.side_both)
    }
    val locale = io.github.iampopovich.myoframe.ui.components.appLocale()
    val sec = stringResource(R.string.unit_s_short)
    Column(modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(
            "$number. ${formatTime(hold.startMs)}-${formatTime(hold.endMs)} · %.1f %s · %s".format(locale, hold.durationMs / 1000f, sec, side),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            stringResource(
                R.string.review_hold_angles,
                hold.mean(Angle.LEFT_KNEE).fmt(), hold.mean(Angle.RIGHT_KNEE).fmt(),
                hold.mean(Angle.LEFT_HIP).fmt(), hold.mean(Angle.RIGHT_HIP).fmt(),
                hold.mean(Angle.TORSO_LEAN).fmt(),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ExportBar(state: OverlayExporter.State, onExport: (ExportFormat) -> Unit, onCancel: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.export_video)) },
            text = {
                Column {
                    listOf(
                        ExportFormat.VERTICAL to R.string.export_vertical,
                        ExportFormat.HORIZONTAL to R.string.export_horizontal,
                        ExportFormat.ORIGINAL to R.string.export_original,
                        ExportFormat.GREEN_SCREEN to R.string.export_green,
                    ).forEach { (f, label) ->
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.fillMaxWidth().clickable { choosing = false; onExport(f) }.padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    when (state) {
        OverlayExporter.State.Idle -> OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.export_video))
        }
        is OverlayExporter.State.Running -> Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.export_running, (state.progress * 100).toInt()), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
        is OverlayExporter.State.Done -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.export_saved), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, state.uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, null))
            }) { Text(stringResource(R.string.export_share)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) }
        }
        is OverlayExporter.State.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.export_failed, state.message), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) }
        }
    }
}

@Composable
private fun Centered(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            content()
        }
    }
}

private fun Float.fmt(): String = if (isNaN()) "—" else "%.0f°".format(Locale.getDefault(), this)

internal fun formatTime(ms: Long): String {
    val s = ms / 1000f
    return "%d:%04.1f".format(Locale.US, (s / 60).toInt(), s % 60)
}