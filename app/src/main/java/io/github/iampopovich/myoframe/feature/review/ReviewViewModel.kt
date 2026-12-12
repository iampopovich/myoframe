package io.github.iampopovich.myoframe.feature.review

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.overlay.ExportFormat
import io.github.iampopovich.myoframe.overlay.OverlayExporter
import io.github.iampopovich.myoframe.overlay.OverlayScene
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.pose.analysis.PoseAnalysis
import io.github.iampopovich.myoframe.pose.analysis.spec.SpecResult
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ReviewUiState {
    data object Empty : ReviewUiState
    data class Analyzing(val progress: Float) : ReviewUiState
    data class Ready(
        val videoUri: Uri,
        val analysis: PoseAnalysis,
        val elapsedMs: Long,
        val exportedPath: String? = null,
        /** Hold specs that matched, plus the chosen rep spec (spec 4.5, step 7). */
        val technique: List<SpecResult> = emptyList(),
        /** Selected rep-based exercise, null = holds and stretches only. */
        val repSpec: String? = null,
        val repOptions: List<String> = emptyList(),
        val exercises: Map<String, Exercise> = emptyMap(),
        /** The chosen exercise needs a denser analysis than the stored one (fps), else null. */
        val neededFps: Float? = null,
    ) : ReviewUiState
    data class Failed(val message: String) : ReviewUiState
}

/** Thin screen adapter over [ReviewSession]; holds no results itself. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val session: ReviewSession,
    private val incoming: IncomingVideos,
    private val exporter: OverlayExporter,
) : ViewModel() {
    val exportState: StateFlow<OverlayExporter.State> = exporter.state

    fun exportVideo(scene: OverlayScene, format: ExportFormat) {
        val ready = state.value as? ReviewUiState.Ready ?: return
        exporter.export(ready.videoUri, scene, format)
    }

    fun cancelExport() = exporter.cancel()
    fun dismissExport() = exporter.dismiss()


    val state: StateFlow<ReviewUiState> = session.state

    init {
        viewModelScope.launch {
            incoming.pending.filterNotNull().collect { incoming.take()?.let(session::analyze) }
        }
    }

    fun onVideoPicked(uri: Uri) = session.analyze(uri)

    fun exportPose() = session.exportPose()

    fun cancelAnalysis() = session.cancel()

    fun selectRepSpec(id: String?) = session.selectRepSpec(id)
    fun reanalyze() = session.reanalyze()
}
