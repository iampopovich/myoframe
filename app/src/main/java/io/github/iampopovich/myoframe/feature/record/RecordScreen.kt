package io.github.iampopovich.myoframe.feature.record

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.iampopovich.myoframe.R
import kotlinx.coroutines.delay

/**
 * "Record set" (spec 4.4): rear camera, 1080p (720p fallback), no audio so no extra permission.
 * A dashed frame reminds to keep the whole body in view. The video is attached to the next set
 * logged for [exerciseId] in [sessionId].
 */
@Composable
fun RecordRoute(sessionId: Long?, exerciseId: String?, onDone: () -> Unit, viewModel: RecordViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    if (!granted) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.record_need_camera))
            Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.record_allow)) }
        }
        return
    }
    Recorder(onBack = onDone, onSaved = { file, ms -> viewModel.saved(file, sessionId, exerciseId, ms); onDone() }, newFile = viewModel::newFile)
}

@Composable
private fun Recorder(onBack: () -> Unit, onSaved: (java.io.File, Long) -> Unit, newFile: () -> java.io.File) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val videoCapture = remember {
        VideoCapture.withOutput(
            Recorder.Builder()
                .setQualitySelector(QualitySelector.fromOrderedList(listOf(Quality.FHD, Quality.HD, Quality.SD)))
                .build(),
        )
    }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, videoCapture)
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            recording?.stop()
            runCatching { future.get().unbindAll() }
        }
    }
    LaunchedEffect(recording) { while (recording != null) { now = System.currentTimeMillis(); delay(250) } }

    Box(Modifier.fillMaxSize()) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        // Framing guide: keep the athlete inside the dashed box, head to feet.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width * 0.6f
            val h = size.height * 0.8f
            drawRect(
                Color.White.copy(alpha = 0.6f),
                topLeft = Offset((size.width - w) / 2, (size.height - h) / 2),
                size = Size(w, h),
                style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 16f))),
            )
        }
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = Color.White)
        }
        Text(
            if (recording != null) "%d:%02d".format((now - startedAt) / 60000, (now - startedAt) / 1000 % 60) else stringResource(R.string.record_hint),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
        )
        FilledIconButton(
            onClick = {
                val active = recording
                if (active != null) {
                    active.stop()
                    recording = null
                } else {
                    val file = newFile()
                    startedAt = System.currentTimeMillis()
                    now = startedAt
                    recording = videoCapture.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
                        .start(ContextCompat.getMainExecutor(context)) { event ->
                            if (event is VideoRecordEvent.Finalize) {
                                if (!event.hasError()) onSaved(file, event.recordingStats.recordedDurationNanos / 1_000_000)
                                else file.delete()
                            }
                        }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(32.dp).size(72.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (recording != null) Color.White else Color(0xFFE53935)),
        ) {
            Icon(
                if (recording != null) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                stringResource(if (recording != null) R.string.record_stop else R.string.record_start),
                tint = if (recording != null) Color(0xFFE53935) else Color.White,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}
