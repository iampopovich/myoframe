package io.github.iampopovich.myoframe.feature.review

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.di.ApplicationScope
import io.github.iampopovich.myoframe.pose.PoseExtractor
import io.github.iampopovich.myoframe.pose.analysis.PoseAnalyzer
import io.github.iampopovich.myoframe.pose.analysis.PoseTrackJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
 * The current video analysis. It lives in the app scope, not in the screen's ViewModel:
 * switching tabs drops the Review entry (and its ViewModel), but the running analysis and
 * its result stay here. Persisting results across process death comes with Room (M4).
 */
@Singleton
class ReviewSession @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val extractor: PoseExtractor,
) {
    private val _state = MutableStateFlow<ReviewUiState>(ReviewUiState.Empty)
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    private var job: Job? = null

    fun analyze(uri: Uri) {
        job?.cancel()
        _state.value = ReviewUiState.Analyzing(0f)
        job = scope.launch {
            val started = System.currentTimeMillis()
            try {
                val track = extractor.extract(uri) { p -> _state.value = ReviewUiState.Analyzing(p) }
                val analysis = PoseAnalyzer().analyze(track)
                _state.value = ReviewUiState.Ready(uri, analysis, System.currentTimeMillis() - started)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = ReviewUiState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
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
}
