package io.github.iampopovich.myoframe.feature.diary

import android.content.Context
import android.net.Uri
import io.github.iampopovich.myoframe.pose.VideoName
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.PoseDao
import io.github.iampopovich.myoframe.tracker.data.PoseTrackInfo
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.ReactionTestEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingCheckEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** One row of the Diary feed: any record type, shown as entered. */
sealed interface DiaryItem {
    val at: Long
    val key: String

    data class Workout(val s: SessionEntity, val sets: Int) : DiaryItem {
        override val at get() = s.startedAt
        override val key get() = "s${s.id}"
    }
    data class Entry(val e: MoodEntryEntity) : DiaryItem {
        override val at get() = e.at
        override val key get() = "e${e.id}"
    }
    data class Check(val c: WellbeingCheckEntity) : DiaryItem {
        override val at get() = c.at
        override val key get() = "c${c.id}"
    }
    data class Reaction(val r: ReactionTestEntity) : DiaryItem {
        override val at get() = r.at
        override val key get() = "r${r.id}"
    }
    /** Body weight has a day, not a time: placed at noon of that day (computed once: sorting reads it a lot). */
    data class Weight(val w: BodyWeightEntity) : DiaryItem {
        override val at = LocalDate.ofEpochDay(w.epochDay).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        override val key get() = "w${w.epochDay}"
    }
    /** [name] = the file name, null when the source never exposed one (photo picker). */
    data class Video(val v: PoseTrackInfo, val name: String?) : DiaryItem {
        override val at get() = v.createdAt
        override val key get() = "v${v.videoUri}"
    }
}

enum class DiaryFilter { All, Workouts, Wellbeing, Body }

fun DiaryItem.matches(f: DiaryFilter): Boolean = when (f) {
    DiaryFilter.All -> true
    DiaryFilter.Workouts -> this is DiaryItem.Workout || this is DiaryItem.Video
    DiaryFilter.Wellbeing -> this is DiaryItem.Entry || this is DiaryItem.Check || this is DiaryItem.Reaction
    DiaryFilter.Body -> this is DiaryItem.Weight
}

/** Items grouped by local day, newest day first. */
fun group(items: List<DiaryItem>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, List<DiaryItem>>> =
    items.sortedByDescending { it.at }
        .groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
        .toList()

/** "Nothing here yet" only once the records were read and the filter leaves nothing (not while loading). */
fun showEmptyState(items: List<DiaryItem>?, filter: DiaryFilter): Boolean = items != null && items.none { it.matches(filter) }

@HiltViewModel
class DiaryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tracker: TrackerRepository,
    private val wellbeing: WellbeingRepository,
    poses: PoseDao,
    private val incoming: IncomingVideos,
) : ViewModel() {
    private val _filter = MutableStateFlow(DiaryFilter.All)
    val filter: StateFlow<DiaryFilter> = _filter.asStateFlow()
    fun setFilter(f: DiaryFilter) { _filter.value = f }

    private val workouts = combine(tracker.finishedSessions, tracker.setCounts) { s, counts -> s.map { DiaryItem.Workout(it, counts[it.id] ?: 0) } }
    private val videos = poses.infos().map { list -> list.map { DiaryItem.Video(it, it.displayName ?: displayName(it.videoUri)) } }.flowOn(Dispatchers.IO)
    private val records = combine(wellbeing.entries, wellbeing.checks, wellbeing.reactions, tracker.allBodyWeights) { e, c, r, w ->
        e.map(DiaryItem::Entry) + c.map(DiaryItem::Check) + r.map(DiaryItem::Reaction) + w.map(DiaryItem::Weight)
    }

    /** All records, newest first; null until the first load finished (then the empty state is real). */
    val items: StateFlow<List<DiaryItem>?> = combine(workouts, videos, records) { a, b, c -> (a + b + c).sortedByDescending { it.at } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The filtered feed grouped by day, built off the main thread; null while loading. */
    val days: StateFlow<List<Pair<LocalDate, List<DiaryItem>>>?> = combine(items, _filter) { all, f -> all?.let { group(it.filter { i -> i.matches(f) }) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Older analyses (before v5) have no stored name: ask the provider; null when it exposes none. */
    private fun displayName(uri: String): String? = VideoName.resolve(context, Uri.parse(uri))

    fun openVideo(uri: String) = incoming.post(Uri.parse(uri))

    fun delete(item: DiaryItem) = viewModelScope.launch {
        when (item) {
            is DiaryItem.Entry -> wellbeing.delete(item.e)
            is DiaryItem.Check -> wellbeing.delete(item.c)
            is DiaryItem.Reaction -> wellbeing.delete(item.r)
            is DiaryItem.Weight -> tracker.deleteBodyWeight(item.w)
            else -> Unit
        }
    }
}
