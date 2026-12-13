package io.github.iampopovich.myoframe.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.feature.body.BodyRoute
import io.github.iampopovich.myoframe.feature.library.ExerciseDetailRoute
import io.github.iampopovich.myoframe.feature.library.LibraryRoute
import io.github.iampopovich.myoframe.feature.plan.PlanRoute
import io.github.iampopovich.myoframe.feature.plan.RoutineRoute
import io.github.iampopovich.myoframe.feature.settings.SettingsRoute
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.unit.sp
import io.github.iampopovich.myoframe.feature.record.RecordRoute
import io.github.iampopovich.myoframe.feature.review.ReviewRoute
import io.github.iampopovich.myoframe.feature.today.TodayRoute
import io.github.iampopovich.myoframe.feature.workout.WorkoutRoute
import io.github.iampopovich.myoframe.feature.wellbeing.CheckInRoute
import io.github.iampopovich.myoframe.feature.wellbeing.JournalRoute
import io.github.iampopovich.myoframe.feature.wellbeing.ReactionRoute
import io.github.iampopovich.myoframe.feature.wellbeing.Who5Route
import io.github.iampopovich.myoframe.feature.assistant.AssistantChatRoute
import io.github.iampopovich.myoframe.feature.assistant.AssistantRoute
import io.github.iampopovich.myoframe.feature.assistant.AssistantSettingsRoute
import io.github.iampopovich.myoframe.feature.assistant.ReportRoute

/**
 * App shell: bottom bar + NavDisplay. It knows only destinations, never a feature's state:
 * every feature is entered through its stateless-for-the-caller Route.
 */
@Composable
fun MyoframeNavHost(modifier: Modifier = Modifier, shell: ShellViewModel = hiltViewModel()) {
    val backStack = rememberNavBackStack(TopLevel.Today)
    // The selected tab is the last top-level key; library and exercise pages sit on top of it.
    val current = backStack.lastOrNull { it is TopLevel } as? TopLevel ?: TopLevel.Today

    fun open(dest: TopLevel) {
        if (dest == current && backStack.last() == dest) return
        // Top-level switch: keep a flat stack [Today, dest] so Back returns to Today.
        backStack.clear()
        backStack.add(TopLevel.Today)
        if (dest != TopLevel.Today) backStack.add(dest)
    }

    val hasIncomingVideo by shell.hasIncomingVideo.collectAsStateWithLifecycle()
    LaunchedEffect(hasIncomingVideo) { if (hasIncomingVideo) open(TopLevel.Review) }

    val navigation = @Composable { horizontal: Boolean ->
        val items: @Composable (@Composable (TopLevel) -> Unit) -> Unit = { item -> TopLevel.entries.forEach { item(it) } }
        if (horizontal) {
            NavigationBar {
                items { dest ->
                    NavigationBarItem(
                        selected = dest == current,
                        onClick = { open(dest) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        label = {
                            // Seven items: a long label ("Assistant", "Тренировка") shrinks a little instead of being clipped.
                            val style = LocalTextStyle.current
                            BasicText(
                                stringResource(dest.label),
                                style = style.copy(color = LocalContentColor.current),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                            )
                        },
                    )
                }
            }
        } else {
            // Seven items with labels do not fit a landscape phone height: only the selected item shows
            // its label, and the rail still scrolls on very short screens.
            // Scaffold already pads for the status bar; the rail's own insets would double it.
            NavigationRail(Modifier.verticalScroll(rememberScrollState()), windowInsets = WindowInsets(0)) {
                items { dest ->
                    NavigationRailItem(
                        selected = dest == current,
                        onClick = { open(dest) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        alwaysShowLabel = false,
                        label = { Text(stringResource(dest.label)) },
                    )
                }
            }
        }
    }
    val content = @Composable { m: Modifier ->
        NavDisplay(
            backStack = backStack,
            modifier = m,
            onBack = { backStack.removeLastOrNull() },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider { destinations(backStack, ::open) },
        )
    }
    // Landscape: a navigation rail on the side keeps the full height for content.
    BoxWithConstraints(modifier) {
        if (maxWidth > maxHeight) {
            Scaffold { padding ->
                Row(Modifier.padding(padding)) {
                    navigation(false)
                    content(Modifier.weight(1f))
                }
            }
        } else {
            Scaffold(bottomBar = { navigation(true) }) { padding -> content(Modifier.padding(padding)) }
        }
    }
}

private fun EntryProviderScope<NavKey>.destinations(backStack: NavBackStack<NavKey>, open: (TopLevel) -> Unit) {
    entry<TopLevel> { key ->
        when (key) {
            TopLevel.Today -> TodayRoute(
                onOpenWorkout = { open(TopLevel.Workout) },
                onCheckIn = { kind -> backStack.add(CheckInKey(kind)) },
                onJournal = { backStack.add(JournalKey) },
            )
            TopLevel.Workout -> WorkoutRoute(
                onPickExercise = { backStack.add(LibraryKey(pick = true)) },
                onRecord = { session, exercise -> backStack.add(RecordKey(session, exercise)) },
                onCheckIn = { kind, session -> backStack.add(CheckInKey(kind, sessionId = session)) },
            )
            TopLevel.Review -> ReviewRoute()
            TopLevel.Plan -> PlanRoute(onOpenRoutine = { backStack.add(RoutineKey(it)) })
            TopLevel.Body -> BodyRoute(onOpenLibrary = { m -> backStack.add(LibraryKey(m?.id)) }, onOpenWellbeing = { backStack.add(JournalKey) })
            TopLevel.Assistant -> AssistantRoute(
                onSettings = { backStack.add(AiSettingsKey) },
                onChat = { backStack.add(AssistantChatKey) },
                onOpenReport = { backStack.add(ReportKey(it)) },
            )
            TopLevel.Settings -> SettingsRoute()
        }
    }
    entry<LibraryKey> { key ->
        LibraryRoute(
            initialMuscle = key.muscle?.let(Muscle::fromId),
            pick = key.pick,
            onOpenExercise = { backStack.add(ExerciseKey(it)) },
            onBack = { backStack.removeLastOrNull() },
        )
    }
    entry<RecordKey> { key ->
        RecordRoute(sessionId = key.sessionId, exerciseId = key.exerciseId, onDone = { backStack.removeLastOrNull() })
    }
    entry<RoutineKey> { key ->
        RoutineRoute(
            routineId = key.id,
            onPickExercise = { backStack.add(LibraryKey(pick = true)) },
            onBack = { backStack.removeLastOrNull() },
        )
    }
    entry<ExerciseKey> { key ->
        ExerciseDetailRoute(exerciseId = key.id, onBack = { backStack.removeLastOrNull() })
    }
    entry<JournalKey> {
        JournalRoute(
            onNew = { kind -> backStack.add(CheckInKey(kind)) },
            onEdit = { id -> backStack.add(CheckInKey(kind = "", entryId = id)) },
            onWho5 = { backStack.add(Who5Key) },
            onReaction = { backStack.add(ReactionKey) },
            onBack = { backStack.removeLastOrNull() },
        )
    }
    entry<CheckInKey> { key ->
        CheckInRoute(kind = key.kind, sessionId = key.sessionId, entryId = key.entryId, onDone = { backStack.removeLastOrNull() })
    }
    entry<Who5Key> { Who5Route(onDone = { backStack.removeLastOrNull() }) }
    entry<ReactionKey> { ReactionRoute(onDone = { backStack.removeLastOrNull() }) }
    entry<AiSettingsKey> { AssistantSettingsRoute(onBack = { backStack.removeLastOrNull() }) }
    entry<AssistantChatKey> {
        AssistantChatRoute(onBack = { backStack.removeLastOrNull() }, onSettings = { backStack.add(AiSettingsKey) })
    }
    entry<ReportKey> { key -> ReportRoute(id = key.id, onBack = { backStack.removeLastOrNull() }) }
}