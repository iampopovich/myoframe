package io.github.iampopovich.myoframe.feature.review

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.pose.analysis.PoseAnalysis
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
    ) : ReviewUiState
    data class Failed(val message: String) : ReviewUiState
}

/** Thin screen adapter over [ReviewSession]; holds no results itself. */
@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val session: ReviewSession,
    private val incoming: IncomingVideos,
) : ViewModel() {

    val state: StateFlow<ReviewUiState> = session.state

    init {
        viewModelScope.launch {
            incoming.pending.filterNotNull().collect { incoming.take()?.let(session::analyze) }
        }
    }

    fun onVideoPicked(uri: Uri) = session.analyze(uri)

    fun exportPose() = session.exportPose()
}
