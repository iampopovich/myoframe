package io.github.iampopovich.myoframe.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.tracker.WorkoutState
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State of the app shell: whether a video should open Review, the running workout for the
 * mini-bar, and the one action of the shared "+" sheet that has no screen of its own (body weight).
 */
@HiltViewModel
class ShellViewModel @Inject constructor(
    incoming: IncomingVideos,
    private val repo: TrackerRepository,
    workout: WorkoutState,
) : ViewModel() {
    val hasIncomingVideo: StateFlow<Boolean> = incoming.pending
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val activeSession: StateFlow<SessionEntity?> = repo.activeSession
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val rest: StateFlow<WorkoutState.Rest?> = workout.rest

    fun saveWeight(kg: Double) = viewModelScope.launch { repo.putBodyWeight(kg) }
}
