package io.github.iampopovich.myoframe.pose

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.pose.analysis.PoseFrame
import io.github.iampopovich.myoframe.pose.analysis.PoseTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Video -> raw PoseTrack (spec 4.5 steps 1-2). Frames are decoded sequentially with MediaCodec
 * ([VideoFrameReader]) and about [targetFps] of them are kept. Detection is done by
 * [RoiPoseTracker], which crops around the athlete: in a phone video shot from a few metres away
 * the person is too small for the model on the full frame.
 */
@Singleton
class PoseExtractor @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun extract(
        uri: Uri,
        targetFps: Float = 15f,
        onProgress: (Float) -> Unit = {},
    ): PoseTrack = withContext(Dispatchers.Default) {
        val landmarker = createLandmarker()
        try {
            try {
                extractWithCodec(uri, landmarker, targetFps, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Codec path failed (unusual format or device quirk): slow but simple fallback.
                Log.w(TAG, "MediaCodec decode failed, falling back to MediaMetadataRetriever", e)
                extractWithRetriever(uri, landmarker, targetFps, onProgress)
            }
        } finally {
            landmarker.close()
        }
    }

    private suspend fun extractWithCodec(
        uri: Uri,
        landmarker: PoseLandmarker,
        targetFps: Float,
        onProgress: (Float) -> Unit,
    ): PoseTrack {
        val durationUs = MediaMetadataRetriever().run {
            try {
                setDataSource(context, uri)
                extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.times(1000)
            } finally {
                release()
            }
        } ?: 0L
        val tracker = RoiPoseTracker(landmarker)
        val stepUs = (1_000_000 / targetFps).toLong()
        var nextUs = 0L
        val out = ArrayList<PoseFrame>()
        var width = 0
        var height = 0
        var detectNs = 0L
        val started = System.nanoTime()
        VideoFrameReader(context, uri).read(
            wanted = { t ->
                // Keep frames on a grid of stepUs; tolerate jitter of half a source frame.
                if (t + stepUs / 4 >= nextUs) { nextUs = maxOf(nextUs + stepUs, t + stepUs / 2); true } else false
            },
            onFrame = { frame ->
                if (width == 0) { width = frame.width; height = frame.height }
                val t0 = System.nanoTime()
                out += PoseFrame(frame.timeUs / 1000, tracker.detect(frame))
                detectNs += System.nanoTime() - t0
                if (durationUs > 0) onProgress((frame.timeUs.toFloat() / durationUs).coerceIn(0f, 1f))
            },
        )
        check(out.isNotEmpty()) { "No frames decoded" }
        val totalMs = (System.nanoTime() - started) / 1_000_000
        Log.i(TAG, "codec path: total $totalMs ms, detect ${detectNs / 1_000_000} ms, frames ${out.size}, ${tracker.stats()}")
        val spanMs = (out.last().timeMs - out.first().timeMs).coerceAtLeast(1)
        return PoseTrack(MODEL_NAME, (out.size - 1) * 1000f / spanMs, width, height, out)
    }

    private suspend fun extractWithRetriever(
        uri: Uri,
        landmarker: PoseLandmarker,
        targetFps: Float,
        onProgress: (Float) -> Unit,
    ): PoseTrack {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: error("No duration in video metadata")
            val tracker = RoiPoseTracker(landmarker)
            val stepMs = (1000f / targetFps).toLong()
            val out = ArrayList<PoseFrame>()
            var width = 0
            var height = 0
            var t = 0L
            while (t < durationMs) {
                currentCoroutineContext().ensureActive()
                val bitmap = retriever.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
                if (bitmap != null) {
                    if (width == 0) { width = bitmap.width; height = bitmap.height }
                    val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
                    out += PoseFrame(t, tracker.detect(BitmapFrame(argb)))
                    if (argb !== bitmap) argb.recycle()
                    bitmap.recycle()
                }
                t += stepMs
                onProgress(t.toFloat() / durationMs)
            }
            return PoseTrack(MODEL_NAME, targetFps, width, height, out)
        } finally {
            retriever.release()
        }
    }

    /** GPU first (several times faster on most phones), CPU if the GPU delegate cannot start. */
    private fun createLandmarker(): PoseLandmarker =
        runCatching { createLandmarker(Delegate.GPU) }
            .onFailure { Log.w(TAG, "GPU delegate unavailable, using CPU", it) }
            .getOrElse { createLandmarker(Delegate.CPU) }

    private fun createLandmarker(delegate: Delegate): PoseLandmarker {
        // IMAGE mode: every crop is a different "image", so MediaPipe's own frame-to-frame
        // tracking (VIDEO mode) does not apply; temporal smoothing happens in :pose:analysis.
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_ASSET).setDelegate(delegate).build())
            .setRunningMode(RunningMode.IMAGE)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .build()
        return PoseLandmarker.createFromOptions(context, options).also { Log.i(TAG, "landmarker on $delegate") }
    }

    companion object {
        const val MODEL_NAME = "pose_landmarker_full"
        private const val MODEL_ASSET = "models/pose_landmarker_full.task"
        private const val TAG = "PoseExtractor"
    }
}
