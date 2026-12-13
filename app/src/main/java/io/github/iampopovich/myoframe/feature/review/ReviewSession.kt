package io.github.iampopovich.myoframe.feature.review

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.di.ApplicationScope
import io.github.iampopovich.myoframe.pose.AnalysisWorker
import io.github.iampopovich.myoframe.pose.PoseStore
import io.github.iampopovich.myoframe.pose.VideoName
import io.github.iampopovich.myoframe.pose.analysis.PoseAnalyzer
import io.github.iampopovich.myoframe.pose.analysis.PoseTrackJson
import io.github.iampopovich.myoframe.pose.analysis.spec.SpecEngine
import io.github.iampopovich.myoframe.pose.analysis.spec.TechniqueSpec
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The current video analysis. Extraction runs in [AnalysisWorker] (survives leaving the app),
 * the raw pose is stored in Room: a video analysed once opens instantly, and the last opened
 * video is restored after the process was killed. Hold detection is cheap and re-run on load.
 */
@Singleton
class ReviewSession @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val store: PoseStore,
    private val repo: TrackerRepository,
    private val index: LibraryIndex,
) {
    private val specs by lazy { TechniqueSpec.bundled() }
    private var repSpec: String? = null
    private val _state = MutableStateFlow<ReviewUiState>(ReviewUiState.Empty)
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    private val prefs = context.getSharedPreferences("review", Context.MODE_PRIVATE)
    private val work = WorkManager.getInstance(context)
    private var observer: Job? = null

    init {
        prefs.getString(KEY_LAST, null)?.let { open(it.toUri(), start = false) }
    }

    fun analyze(uri: Uri) {
        // Picker URIs can be kept across restarts; shared ones cannot, then this is a no-op.
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit { putString(KEY_LAST, uri.toString()) }
        open(uri, start = true)
    }

    /**
     * Stops a running analysis (it can take minutes on a long video) and forgets the video, so
     * it is not resumed or restored after a restart. Already stored poses stay in Room.
     */
    fun cancel() {
        observer?.cancel()
        observer = null
        work.cancelUniqueWork(AnalysisWorker.UNIQUE)
        prefs.edit { remove(KEY_LAST) }
        _state.value = ReviewUiState.Empty
    }

    private fun open(uri: Uri, start: Boolean, force: Boolean = false) {
        observer?.cancel()
        _state.value = ReviewUiState.Analyzing(0f)
        observer = scope.launch {
            if (!force) repSpec = hintedSpec(uri) ?: store.repSpec(uri.toString())
            if (!force && showStored(uri)) return@launch
            val tag = TAG_PREFIX + uri
            val running = work.getWorkInfosByTagFlow(tag).first().any { !it.state.isFinished }
            var watchId: java.util.UUID? = null
            if (start && !running) {
                // The name is read now, while the picker/share grant certainly holds.
                val name = withContext(Dispatchers.IO) { VideoName.resolve(context, uri) }
                val request = OneTimeWorkRequestBuilder<AnalysisWorker>()
                    .setInputData(workDataOf(AnalysisWorker.KEY_URI to uri.toString(), AnalysisWorker.KEY_FPS to fpsFor(repSpec), AnalysisWorker.KEY_NAME to name))
                    .addTag(tag)
                    .build()
                watchId = request.id
                work.enqueueUniqueWork(AnalysisWorker.UNIQUE, ExistingWorkPolicy.REPLACE, request).await()
            } else if (!start && !running) {
                // Restored after a restart, never finished: nothing to show.
                _state.value = ReviewUiState.Empty
                return@launch
            }
            // Only this video's work: the tag carries the URI. A re-analysis leaves the old
            // finished work under the same tag: watch the new request, else the running one.
            work.getWorkInfosByTagFlow(tag).collect { infos ->
                val info = infos.firstOrNull { it.id == watchId }
                    ?: infos.firstOrNull { !it.state.isFinished }
                    ?: infos.lastOrNull() ?: return@collect
                when (info.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        if (!showStored(uri)) _state.value = ReviewUiState.Failed("no result")
                        observer?.cancel()
                    }
                    WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                        _state.value = ReviewUiState.Failed(info.outputData.getString(AnalysisWorker.KEY_ERROR) ?: "analysis stopped")
                        observer?.cancel()
                    }
                    else -> _state.value = ReviewUiState.Analyzing(info.progress.getFloat(AnalysisWorker.KEY_PROGRESS, 0f))
                }
            }
        }
    }

    private suspend fun showStored(uri: Uri): Boolean {
        val stored = store.load(uri.toString()) ?: return false
        val analysis = withContext(Dispatchers.Default) { PoseAnalyzer().analyze(stored.track) }
        _state.value = withTechnique(ReviewUiState.Ready(uri, analysis, stored.analysisMs))
        return true
    }

    /** Rep-based spec chosen by the user ("which exercise is this?"); holds are recognised alone. */
    fun selectRepSpec(id: String?) {
        repSpec = id
        val ready = _state.value as? ReviewUiState.Ready ?: return
        scope.launch {
            store.setRepSpec(ready.videoUri.toString(), id)
            _state.value = withTechnique(ready)
        }
    }

    /** Analyses the open video again at the frame rate the chosen exercise needs (jump rope: 30). */
    fun reanalyze() {
        val ready = _state.value as? ReviewUiState.Ready ?: return
        open(ready.videoUri, start = true, force = true)
    }

    private fun fpsFor(spec: String?): Float =
        if (specs.firstOrNull { it.exercise == spec }?.rep?.mode == "cycle") AnalysisWorker.FAST_FPS else AnalysisWorker.DEFAULT_FPS

    private suspend fun withTechnique(ready: ReviewUiState.Ready): ReviewUiState.Ready = withContext(Dispatchers.Default) {
        val a = ready.analysis
        val needFps = fpsFor(repSpec)
        val holdResults = specs.filter { it.kind == TechniqueSpec.Kind.hold }
            .map { SpecEngine.evaluate(it, a.features, a.holds) }
            .filter { it.segments.isNotEmpty() }
            .sortedBy { it.segments.first().startMs }
        val repResult = specs.firstOrNull { it.exercise == repSpec }?.let { SpecEngine.evaluate(it, a.features, a.holds) }
        ready.copy(
            technique = listOfNotNull(repResult) + holdResults,
            repSpec = repSpec,
            repOptions = specs.filter { it.kind == TechniqueSpec.Kind.reps }.map { it.exercise },
            exercises = index.get().exercises.filter { e -> specs.any { it.exercise == e.id } }.associateBy { it.id },
            // 15 fps sees only ~2/3 of the hops (unit test "hops survive smoothing").
            neededFps = needFps.takeIf { a.raw.fps < needFps - 1 },
        )
    }

    /** A video recorded for a set already says which exercise it is. */
    private suspend fun hintedSpec(uri: Uri): String? {
        if (uri.scheme != "file") return null
        val id = repo.mediaByPath(uri.path ?: return null)?.exerciseId ?: return null
        return specs.firstOrNull { it.exercise == id && it.kind == TechniqueSpec.Kind.reps }?.exercise
    }

    /**
     * Writes the raw PoseTrack as JSON to the app's external files dir (no permission needed,
     * reachable with adb pull) for fixtures and debugging. Only numbers, never the video.
     */
    fun exportPose() {
        val ready = _state.value as? ReviewUiState.Ready ?: return
        scope.launch {
            val path = withContext(Dispatchers.IO) {
                val dir = File(context.getExternalFilesDir(null), "pose").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val file = File(dir, "pose_$stamp.pose.json")
                file.writeText(PoseTrackJson.encode(ready.analysis.raw))
                file.absolutePath
            }
            _state.update { (it as? ReviewUiState.Ready)?.copy(exportedPath = path) ?: it }
        }
    }

    private companion object {
        const val KEY_LAST = "last_uri"
        const val TAG_PREFIX = "video:"
    }
}