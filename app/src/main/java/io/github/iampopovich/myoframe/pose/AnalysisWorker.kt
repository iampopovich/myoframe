package io.github.iampopovich.myoframe.pose

import android.content.Context
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Video -> PoseTrack in the background (spec 7.3). WorkManager keeps it running when the user
 * leaves the app; the result goes to [PoseStore], the screen only observes.
 */
@HiltWorker
class AnalysisWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val extractor: PoseExtractor,
    private val store: PoseStore,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uri = inputData.getString(KEY_URI) ?: return Result.failure()
        val fps = inputData.getFloat(KEY_FPS, DEFAULT_FPS)
        val started = System.currentTimeMillis()
        return try {
            var last = -1
            val track = extractor.extract(uri.toUri(), targetFps = fps) { p ->
                val pct = (p * 100).toInt()
                if (pct != last) { last = pct; setProgressAsync(workDataOf(KEY_PROGRESS to p)) }
            }
            store.save(uri, track, System.currentTimeMillis() - started, inputData.getString(KEY_NAME))
            Result.success()
        } catch (e: SecurityException) {
            // Access to a shared/picked video ends with the process that received it.
            Result.failure(workDataOf(KEY_ERROR to "no access to the video any more, open it again"))
        } catch (e: Exception) {
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: e.javaClass.simpleName)))
        }
    }

    companion object {
        const val UNIQUE = "pose-analysis"
        const val KEY_URI = "uri"
        /** File name resolved at import (picker/share grants may be gone later). */
        const val KEY_NAME = "name"
        /** Frames per second to analyse: 15 by default, 30 for fast cycles such as jump rope. */
        const val KEY_FPS = "fps"
        const val DEFAULT_FPS = 15f
        const val FAST_FPS = 30f
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
    }
}
