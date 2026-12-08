package io.github.iampopovich.myoframe.pose

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.pose.analysis.PoseFrame
import io.github.iampopovich.myoframe.pose.analysis.PoseTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Video -> raw PoseTrack (spec 4.5 steps 1-2). Frames are decoded sequentially in small batches
 * (getFramesAtIndex), every n-th frame is kept to reach about [targetFps]. Detection itself is
 * done by [RoiPoseTracker], which crops around the athlete: in a phone video shot from a few
 * metres away the person is too small for the model on the full frame.
 */
@Singleton
class PoseExtractor @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun extract(
        uri: Uri,
        targetFps: Float = 15f,
        onProgress: (Float) -> Unit = {},
    ): PoseTrack = withContext(Dispatchers.Default) {
        val retriever = MediaMetadataRetriever()
        val landmarker = createLandmarker()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: error("No duration in video metadata")
            val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()
            val tracker = RoiPoseTracker(landmarker)
            val frames = if (frameCount != null && frameCount > 0) {
                extractByIndex(retriever, tracker, frameCount, durationMs, targetFps, onProgress)
            } else {
                // Some containers do not report a frame count: fall back to a seek per frame.
                extractByTime(retriever, tracker, durationMs, targetFps, onProgress)
            }
            PoseTrack(
                model = MODEL_NAME,
                fps = frames.fps,
                width = frames.width,
                height = frames.height,
                frames = frames.list,
            )
        } finally {
            landmarker.close()
            retriever.release()
        }
    }

    private class Extracted(val list: List<PoseFrame>, val width: Int, val height: Int, val fps: Float)

    private suspend fun extractByIndex(
        retriever: MediaMetadataRetriever,
        tracker: RoiPoseTracker,
        frameCount: Int,
        durationMs: Long,
        targetFps: Float,
        onProgress: (Float) -> Unit,
    ): Extracted {
        val sourceFps = frameCount * 1000f / durationMs
        val step = (sourceFps / targetFps).roundToInt().coerceAtLeast(1)
        // ARGB_8888 straight from the decoder: MediaPipe needs it and crops stay sharp.
        val params = MediaMetadataRetriever.BitmapParams().apply { preferredConfig = Bitmap.Config.ARGB_8888 }
        val out = ArrayList<PoseFrame>(frameCount / step + 1)
        var width = 0
        var height = 0
        var index = 0
        while (index < frameCount) {
            coroutineContext.ensureActive()
            val count = minOf(BATCH, frameCount - index)
            // Sequential decode of a short run is much cheaper than a seek per frame.
            val batch = retriever.getFramesAtIndex(index, count, params)
            batch.forEachIndexed { k, bitmap ->
                val frameIndex = index + k
                if (frameIndex % step == 0) {
                    val timeMs = frameIndex.toLong() * durationMs / frameCount
                    if (width == 0) { width = bitmap.width; height = bitmap.height }
                    out += PoseFrame(timeMs, tracker.detect(bitmap))
                }
                bitmap.recycle()
            }
            index += count
            onProgress(index.toFloat() / frameCount)
        }
        return Extracted(out, width, height, sourceFps / step)
    }

    private suspend fun extractByTime(
        retriever: MediaMetadataRetriever,
        tracker: RoiPoseTracker,
        durationMs: Long,
        targetFps: Float,
        onProgress: (Float) -> Unit,
    ): Extracted {
        val stepMs = (1000f / targetFps).toLong()
        val out = ArrayList<PoseFrame>()
        var width = 0
        var height = 0
        var t = 0L
        while (t < durationMs) {
            coroutineContext.ensureActive()
            val bitmap = retriever.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
            if (bitmap != null) {
                if (width == 0) { width = bitmap.width; height = bitmap.height }
                val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
                out += PoseFrame(t, tracker.detect(argb))
                if (argb !== bitmap) argb.recycle()
                bitmap.recycle()
            }
            t += stepMs
            onProgress(t.toFloat() / durationMs)
        }
        return Extracted(out, width, height, targetFps)
    }

    private fun createLandmarker(): PoseLandmarker {
        // IMAGE mode: every crop is a different "image", so MediaPipe's own frame-to-frame
        // tracking (VIDEO mode) does not apply; temporal smoothing happens in :pose:analysis.
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build())
            .setRunningMode(RunningMode.IMAGE)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .build()
        return PoseLandmarker.createFromOptions(context, options)
    }

    companion object {
        const val MODEL_NAME = "pose_landmarker_full"
        private const val MODEL_ASSET = "models/pose_landmarker_full.task"
        private const val BATCH = 4
    }
}
