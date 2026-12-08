package io.github.iampopovich.myoframe.tracker

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Transient state of the running workout that is not worth a table: the rest timer and the
 * exercises added on the fly. App-scoped so that switching tabs keeps it (sets are in Room).
 */
@Singleton
class WorkoutState @Inject constructor() {
    data class Rest(val endsAt: Long, val durationS: Int)

    private val _rest = MutableStateFlow<Rest?>(null)
    val rest: StateFlow<Rest?> = _rest.asStateFlow()

    private val _extra = MutableStateFlow<List<String>>(emptyList())
    /** Exercise ids added during the session, in order. */
    val extraExercises: StateFlow<List<String>> = _extra.asStateFlow()

    var restDurationS: Int = 90
        private set

    fun startRest() { _rest.value = Rest(System.currentTimeMillis() + restDurationS * 1000L, restDurationS) }
    fun adjustRest(deltaS: Int) {
        restDurationS = (restDurationS + deltaS).coerceIn(15, 600)
        _rest.update { it?.copy(endsAt = it.endsAt + deltaS * 1000L, durationS = restDurationS) }
    }
    fun stopRest() { _rest.value = null }

    private val _records = MutableStateFlow<Set<Long>>(emptySet())
    /** Ids of sets logged in this session that set a new estimated 1RM. */
    val records: StateFlow<Set<Long>> = _records.asStateFlow()
    fun markRecord(setId: Long) = _records.update { it + setId }

    fun addExercise(id: String) = _extra.update { if (id in it) it else it + id }

    fun reset() {
        _rest.value = null
        _extra.value = emptyList()
        _records.value = emptySet()
    }
}
