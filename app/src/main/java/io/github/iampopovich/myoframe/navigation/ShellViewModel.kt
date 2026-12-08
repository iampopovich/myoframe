package io.github.iampopovich.myoframe.navigation

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.pose.IncomingVideos
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import androidx.lifecycle.viewModelScope
import javax.inject.Inject

/** State of the app shell itself: only "is there something that should open Review". */
@HiltViewModel
class ShellViewModel @Inject constructor(incoming: IncomingVideos) : ViewModel() {
    val hasIncomingVideo: StateFlow<Boolean> = incoming.pending
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}
