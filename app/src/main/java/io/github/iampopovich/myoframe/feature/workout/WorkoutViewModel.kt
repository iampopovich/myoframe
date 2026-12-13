package io.github.iampopovich.myoframe.feature.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.catalog.ExercisePicker
import io.github.iampopovich.myoframe.catalog.PickTarget
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.tracker.StartWorkout
import io.github.iampopovich.myoframe.tracker.WorkoutState
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.tracker.data.RoutineSlotEntity
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import io.github.iampopovich.myoframe.tracker.logic.SetResult
import io.github.iampopovich.myoframe.tracker.logic.Strength
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One exercise of the running workout with everything the card needs. */
data class ExerciseBlock(
    val exerciseId: String,
    val exercise: Exercise?,
    val target: RoutineSlotEntity?,
    val sets: List<SetEntity>,
    val last: List<SetEntity>,
    val suggestion: Strength.Suggestion,
) {
    val hold: Boolean get() = exercise?.hold == true
}

sealed interface WorkoutUiState {
    data object Loading : WorkoutUiState
    data class Idle(val routines: List<RoutineEntity>) : WorkoutUiState
    data class Active(
        val session: SessionEntity,
        val blocks: List<ExerciseBlock>,
        val rest: WorkoutState.Rest?,
        val records: Set<Long>,
        /** Set id -> video file of that set. */
        val videos: Map<Long, String> = emptyMap(),
    ) : WorkoutUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WorkoutViewModel @Inject constructor(
    private val repo: TrackerRepository,
    private val workout: WorkoutState,
    private val picker: ExercisePicker,
    private val startWorkout: StartWorkout,
    private val incoming: IncomingVideos,
    wellbeing: WellbeingRepository,
    index: LibraryIndex,
) : ViewModel() {
    private val catalog = flow { emit(index.get().exercises.associateBy { it.id }) }
    private val lastCache = mutableMapOf<String, List<SetEntity>>()

    val state: StateFlow<WorkoutUiState> = repo.activeSession.flatMapLatest { session ->
        if (session == null) return@flatMapLatest repo.routines.mapLatest { WorkoutUiState.Idle(it) }
        val slots = session.routineId?.let { repo.slots(it) } ?: flowOf(emptyList())
        combine(repo.sets(session.id), slots, workout.extraExercises, catalog, combine(workout.rest, workout.records, ::Pair)) {
                sets, slotList, extra, cat, (rest, records) ->
            val order = (slotList.map { it.exerciseId } + sets.map { it.exerciseId } + extra).distinct()
            val blocks = order.map { id ->
                val last = lastCache.getOrPut(id) { repo.lastSets(id, session.id) }
                val slot = slotList.firstOrNull { it.exerciseId == id }
                val lastResults = last.map { SetResult(it.weight, it.reps ?: it.durationS, it.kind == SetEntity.KIND_WARMUP) }
                ExerciseBlock(
                    exerciseId = id,
                    exercise = cat[id],
                    target = slot,
                    sets = sets.filter { it.exerciseId == id },
                    last = last,
                    suggestion = Strength.suggest(lastResults, slot?.repsMin ?: 8, slot?.repsMax ?: 12),
                )
            }
            WorkoutUiState.Active(session, blocks, rest, records)
        }.combine(repo.mediaOfSession(session.id)) { active, media ->
            active.copy(videos = media.mapNotNull { m -> m.setId?.let { it to m.path } }.toMap())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkoutUiState.Loading)

    /** Whether the running session already has a "before" wellbeing entry. */
    val hasPreEntry: StateFlow<Boolean> = repo.activeSession.flatMapLatest { s ->
        if (s == null) flowOf(true) else wellbeing.entriesOfSession(s.id).map { list -> list.any { it.kind == MoodEntryEntity.KIND_PRE } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun start(routineId: Long?) = viewModelScope.launch { startWorkout(routineId) }

    fun logSet(block: ExerciseBlock, weight: Double?, amount: Int?, rir: Int?, warmup: Boolean) {
        val s = (state.value as? WorkoutUiState.Active)?.session ?: return
        viewModelScope.launch {
            val (id, record) = repo.logSet(
                s.id, block.exerciseId, weight,
                reps = if (block.hold) null else amount,
                durationS = if (block.hold) amount else null,
                rir = rir, warmup = warmup,
            )
            if (record) workout.markRecord(id)
            workout.startRest()
        }
    }

    /** Opens a set video in Review (same path as "Share -> Myoframe"). */
    fun openVideo(path: String) = incoming.post(android.net.Uri.fromFile(java.io.File(path)))

    fun deleteSet(set: SetEntity) = viewModelScope.launch { repo.deleteSet(set) }
    fun requestExercise() = picker.request(PickTarget.Workout)
    fun adjustRest(delta: Int) = workout.adjustRest(delta)
    fun stopRest() = workout.stopRest()

    fun finish(rpe: Int? = null) {
        val s = (state.value as? WorkoutUiState.Active)?.session ?: return
        viewModelScope.launch {
            repo.finishSession(s.id, rpe)
            workout.reset()
            lastCache.clear()
        }
    }

    fun discard() {
        val s = (state.value as? WorkoutUiState.Active)?.session ?: return
        viewModelScope.launch { repo.discardSession(s.id); workout.reset(); lastCache.clear() }
    }
}