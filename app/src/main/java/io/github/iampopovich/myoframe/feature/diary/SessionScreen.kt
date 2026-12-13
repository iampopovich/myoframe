package io.github.iampopovich.myoframe.feature.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material3.ListItem
import io.github.iampopovich.myoframe.ui.components.SectionHeader
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.feature.wellbeing.entryBody
import io.github.iampopovich.myoframe.feature.wellbeing.formatAt
import io.github.iampopovich.myoframe.feature.wellbeing.formatTime
import io.github.iampopovich.myoframe.feature.wellbeing.kindTitle
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import io.github.iampopovich.myoframe.ui.components.appLocale
import io.github.iampopovich.myoframe.ui.components.formatKg
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.io.File
import java.util.Locale

data class SessionDetail(
    val session: SessionEntity? = null,
    /** Exercise id -> its sets in order. */
    val sets: List<Pair<String, List<SetEntity>>> = emptyList(),
    val exercises: Map<String, Exercise> = emptyMap(),
    /** Set id -> video file of that set. */
    val videos: Map<Long, String> = emptyMap(),
    val entries: List<MoodEntryEntity> = emptyList(),
)

@HiltViewModel(assistedFactory = SessionViewModel.Factory::class)
class SessionViewModel @AssistedInject constructor(
    repo: TrackerRepository,
    wellbeing: WellbeingRepository,
    index: LibraryIndex,
    private val incoming: IncomingVideos,
    @Assisted id: Long,
) : ViewModel() {
    @AssistedFactory
    interface Factory { fun create(id: Long): SessionViewModel }

    private val catalog = flow { emit(index.get().exercises.associateBy { it.id }) }

    val state: StateFlow<SessionDetail> = combine(repo.session(id), repo.sets(id), repo.mediaOfSession(id), wellbeing.entriesOfSession(id), catalog) { s, sets, media, entries, cat ->
        SessionDetail(
            session = s,
            sets = sets.groupBy { it.exerciseId }.toList(),
            exercises = cat,
            videos = media.mapNotNull { m -> m.setId?.let { it to m.path } }.toMap(),
            entries = entries.sortedBy { it.at },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionDetail())

    /** Opens a set video in the video review (same path as "Share -> Myoframe"). */
    fun openVideo(path: String) = incoming.post(android.net.Uri.fromFile(File(path)))
}

/** A finished workout: sets as logged, session effort, and the before/after wellbeing entries. */
@Composable
fun SessionRoute(
    id: Long,
    onBack: () -> Unit,
    onOpenVideo: () -> Unit,
    onEditEntry: (Long) -> Unit,
    viewModel: SessionViewModel = hiltViewModel<SessionViewModel, SessionViewModel.Factory>(key = "session$id", creationCallback = { it.create(id) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lang = catalogLanguage()
    val locale = appLocale()
    val sec = stringResource(R.string.unit_s_short)
    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.workout_title), onBack)
        val s = state.session ?: return@Column
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                val minutes = (((s.endedAt ?: s.startedAt) - s.startedAt) / 60_000).toInt()
                ListItem(
                    headlineContent = { Text(formatAt(s.startedAt, locale)) },
                    supportingContent = {
                        Text(
                            listOfNotNull(
                                pluralStringResource(R.plurals.diary_minutes, minutes, minutes),
                                s.rpe?.let { stringResource(R.string.diary_rpe, it) },
                                s.note.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                        )
                    },
                    leadingContent = { Icon(Icons.Outlined.FitnessCenter, contentDescription = null) },
                )
            }
            state.sets.forEach { (exerciseId, sets) ->
                item(key = "x$exerciseId") { SectionHeader(state.exercises[exerciseId]?.name?.get(lang) ?: exerciseId) }
                items(sets, key = { "set${it.id}" }) { set ->
                    ListItem(
                        headlineContent = { Text("${sets.indexOf(set) + 1}. ${setLine(set, sec, locale)}") },
                        trailingContent = state.videos[set.id]?.let { path ->
                            {
                                IconButton(onClick = { viewModel.openVideo(path); onOpenVideo() }) {
                                    Icon(Icons.Outlined.PlayCircle, stringResource(R.string.record_open))
                                }
                            }
                        },
                    )
                }
            }
            if (state.entries.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.diary_session_entries)) }
                items(state.entries, key = { "e${it.id}" }) { e ->
                    ListItem(
                        headlineContent = { Text(formatTime(e.at, locale) + " · " + kindTitle(e.kind)) },
                        supportingContent = { Text(entryBody(e)) },
                        leadingContent = { Icon(Icons.Outlined.Mood, contentDescription = null) },
                        modifier = Modifier.clickable { onEditEntry(e.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun setLine(s: SetEntity, secondsUnit: String, locale: Locale): String {
    val amount = s.reps?.let { "$it" } ?: s.durationS?.let { "$it $secondsUnit" } ?: "—"
    val base = if (s.weight != null) "${formatKg(s.weight, locale)} × $amount" else amount
    val rir = s.rir?.let { " · RIR $it" } ?: ""
    val warm = if (s.kind == SetEntity.KIND_WARMUP) " · ${stringResource(R.string.workout_warmup)}" else ""
    return base + rir + warm
}
