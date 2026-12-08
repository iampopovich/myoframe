package io.github.iampopovich.myoframe.pose

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Videos shared to the app from outside ("Share -> Myoframe", "Open with").
 * The Activity only posts here; the shell switches to Review and the Review feature consumes it,
 * so neither the Activity nor the shell knows the Review state.
 */
@Singleton
class IncomingVideos @Inject constructor() {
    private val _pending = MutableStateFlow<Uri?>(null)
    val pending: StateFlow<Uri?> = _pending.asStateFlow()

    fun post(uri: Uri) { _pending.value = uri }

    /** Returns the pending video once and clears it. */
    fun take(): Uri? = _pending.value.also { _pending.value = null }
}
