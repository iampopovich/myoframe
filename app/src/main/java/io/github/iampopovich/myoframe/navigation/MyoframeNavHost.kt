package io.github.iampopovich.myoframe.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.feature.assistant.AssistantChatRoute
import io.github.iampopovich.myoframe.feature.assistant.AssistantRoute
import io.github.iampopovich.myoframe.feature.assistant.AssistantSettingsRoute
import io.github.iampopovich.myoframe.feature.assistant.ReportRoute
import io.github.iampopovich.myoframe.feature.assistant.ArtifactsRoute
import io.github.iampopovich.myoframe.feature.assistant.MemoryRoute
import io.github.iampopovich.myoframe.feature.assistant.SkillsRoute
import io.github.iampopovich.myoframe.feature.assistant.ProfileRoute
import io.github.iampopovich.myoframe.feature.diary.DiaryDayRoute
import io.github.iampopovich.myoframe.feature.diary.DiaryRoute
import io.github.iampopovich.myoframe.feature.diary.SessionRoute
import io.github.iampopovich.myoframe.feature.library.ExerciseDetailRoute
import io.github.iampopovich.myoframe.feature.library.LibraryRoute
import io.github.iampopovich.myoframe.feature.plan.PlanRoute
import io.github.iampopovich.myoframe.feature.plan.RoutineRoute
import io.github.iampopovich.myoframe.feature.record.RecordRoute
import io.github.iampopovich.myoframe.feature.review.ReviewRoute
import io.github.iampopovich.myoframe.feature.settings.AboutRoute
import io.github.iampopovich.myoframe.feature.settings.HelpRoute
import io.github.iampopovich.myoframe.feature.settings.SettingsRoute
import io.github.iampopovich.myoframe.feature.today.TodayRoute
import io.github.iampopovich.myoframe.feature.weight.WeightRoute
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.feature.wellbeing.CheckInRoute
import io.github.iampopovich.myoframe.feature.wellbeing.ReactionRoute
import io.github.iampopovich.myoframe.feature.wellbeing.Who5Route
import io.github.iampopovich.myoframe.feature.workout.ForgottenWorkoutDialog
import io.github.iampopovich.myoframe.feature.workout.WorkoutRoute
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import java.time.LocalDate

/**
 * App shell: top app bar with the overflow menu (top-level screens only), bottom bar or rail,
 * the shared "+" on Today and Diary, and the running-workout mini-bar. It knows only
 * destinations, never a feature's state: every feature is entered through its Route.
 */
@Composable
fun MyoframeNavHost(modifier: Modifier = Modifier, shell: ShellViewModel = hiltViewModel()) {
    val backStack = rememberNavBackStack(TopLevel.Today)
    // The selected tab is the last top-level key; other screens sit on top of it.
    val current = backStack.lastOrNull { it is TopLevel } as? TopLevel ?: TopLevel.Today
    val top = backStack.lastOrNull()
    val onTopLevel = top is TopLevel
    // The running workout and the camera are full-screen flows: no navigation around them.
    val fullScreen = top is ActiveWorkoutKey || top is RecordKey
    val nav = Navigator(backStack)
    // Activity-level owner for the tabs' ViewModels (see destinations()).
    val tabOwner = checkNotNull(LocalViewModelStoreOwner.current)

    val hasIncomingVideo by shell.hasIncomingVideo.collectAsStateWithLifecycle()
    LaunchedEffect(hasIncomingVideo) { if (hasIncomingVideo && backStack.lastOrNull() !is ReviewKey) nav.openReview() }
    val running by shell.running.collectAsStateWithLifecycle()
    val rest by shell.rest.collectAsStateWithLifecycle()

    var adding by rememberSaveable { mutableStateOf(false) }
    var weighing by rememberSaveable { mutableStateOf(false) }
    var askForgotten by rememberSaveable { mutableStateOf(false) }

    val navigation = @Composable { horizontal: Boolean ->
        if (horizontal) {
            NavigationBar {
                TopLevel.entries.forEach { dest ->
                    NavigationBarItem(
                        selected = dest == current,
                        onClick = { nav.open(dest) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        label = { Text(stringResource(dest.label), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        } else {
            // Scaffold already pads for the system bars; the rail's own insets would double them.
            NavigationRail(windowInsets = WindowInsets(0)) {
                TopLevel.entries.forEach { dest ->
                    NavigationRailItem(
                        selected = dest == current,
                        onClick = { nav.open(dest) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        label = { Text(stringResource(dest.label), maxLines = 1, softWrap = false) },
                    )
                }
            }
        }
    }
    val topBar = @Composable {
        if (onTopLevel) {
            ShellTopBar(
                title = stringResource(current.label),
                onSettings = { backStack.add(SettingsKey()) },
                onHelp = { backStack.add(HelpKey) },
                onAbout = { backStack.add(AboutKey) },
                actions = {
                    if (current == TopLevel.Assistant) {
                        IconButton(onClick = { backStack.add(SettingsKey(SettingsKey.ASSISTANT)) }) {
                            Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.as_settings))
                        }
                    }
                },
            )
        }
    }
    val fab = @Composable { if (onTopLevel && (current == TopLevel.Today || current == TopLevel.Diary)) AddFab { adding = true } }
    val miniBar = @Composable {
        val w = running
        if (onTopLevel && w != null) WorkoutMiniBar(w, rest, onOpen = { backStack.add(ActiveWorkoutKey) }, onForgotten = { askForgotten = true })
    }
    // Created here, outside the portrait/landscape branches below: their state is keyed by the position in
    // the composition, so inside a branch a rotation made new ones and every pushed screen lost its
    // ViewModel and saved state (Review's player position, the weight period).
    val entryDecorators = listOf(
        rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
        rememberViewModelStoreNavEntryDecorator<NavKey>(),
    )
    val content = @Composable { m: Modifier ->
        NavDisplay(
            backStack = backStack,
            modifier = m,
            onBack = { backStack.removeLastOrNull() },
            entryDecorators = entryDecorators,
            entryProvider = entryProvider { destinations(nav, tabOwner) },
        )
    }
    BoxWithConstraints(modifier) {
        if (maxWidth > maxHeight) {
            // Landscape: a rail on the side keeps the height for content.
            Scaffold(topBar = topBar, floatingActionButton = fab) { padding ->
                Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
                    if (!fullScreen) navigation(false)
                    Column(Modifier.weight(1f)) {
                        content(Modifier.weight(1f))
                        miniBar()
                    }
                }
            }
        } else {
            Scaffold(
                topBar = topBar,
                floatingActionButton = fab,
                bottomBar = {
                    if (!fullScreen) Column {
                        miniBar()
                        navigation(true)
                    }
                },
            ) { padding ->
                // Consumed, or a screen with a text field adds the height of the bottom bar to that of the keyboard.
                content(Modifier.padding(padding).consumeWindowInsets(padding))
            }
        }
    }

    if (adding) {
        AddSheet(onDismiss = { adding = false }) { action ->
            adding = false
            when (action) {
                AddAction.Workout -> backStack.add(ActiveWorkoutKey)
                AddAction.CheckIn -> backStack.add(CheckInKey(MoodEntryEntity.KIND_MORNING))
                AddAction.Note -> backStack.add(CheckInKey(MoodEntryEntity.KIND_ADHOC))
                AddAction.BodyWeight -> weighing = true
                AddAction.Who5 -> backStack.add(Who5Key)
                AddAction.Reaction -> backStack.add(ReactionKey)
                AddAction.Video -> nav.openReview(pick = true)
            }
        }
    }
    if (weighing) WeightDialog(onDismiss = { weighing = false }) { kg -> shell.saveWeight(kg); weighing = false }
    val forgotten = running
    if (askForgotten && forgotten != null) {
        ForgottenWorkoutDialog(
            forgotten,
            onFinish = { askForgotten = false; shell.finishForgotten(forgotten.session.id) },
            onDiscard = { askForgotten = false; shell.discard(forgotten.session.id) },
            onContinue = { askForgotten = false; backStack.add(ActiveWorkoutKey) },
            onDismiss = { askForgotten = false },
        )
    }
    LaunchedEffect(forgotten == null) { if (forgotten == null) askForgotten = false }
}

/** Navigation actions shared by the shell and the destinations. */
private class Navigator(val backStack: NavBackStack<NavKey>) {
    fun open(dest: TopLevel) {
        if (backStack.lastOrNull() == dest) return
        // Top-level switch: keep a flat stack [Today, dest] so Back returns to Today.
        backStack.clear()
        backStack.add(TopLevel.Today)
        if (dest != TopLevel.Today) backStack.add(dest)
    }

    fun back() { backStack.removeLastOrNull() }

    /** Review on top; an older Review entry is dropped so only one exists (its state is app-scoped). */
    fun openReview(pick: Boolean = false) {
        backStack.removeAll { it is ReviewKey }
        backStack.add(ReviewKey(pick))
    }
}

private fun EntryProviderScope<NavKey>.destinations(nav: Navigator, tabOwner: ViewModelStoreOwner) {
    val backStack = nav.backStack
    // A tab switch clears the back stack, which would drop the tab's entry ViewModel and make every
    // visit re-query Room, re-sort and re-group the data and compose an empty screen first. Tabs
    // therefore keep their ViewModels at activity level: a revisit shows the cached state at once.
    entry<TopLevel> { key -> CompositionLocalProvider(LocalViewModelStoreOwner provides tabOwner) {
        when (key) {
            TopLevel.Today -> TodayRoute(
                onOpenWorkout = { backStack.add(ActiveWorkoutKey) },
                onCheckIn = { kind -> backStack.add(CheckInKey(kind)) },
                onOpenPlan = { nav.open(TopLevel.Plan) },
                onOpenWeight = { backStack.add(WeightKey) },
            )
            TopLevel.Diary -> DiaryRoute(onOpenDay = { backStack.add(DiaryDayKey(it.toEpochDay())) })
            TopLevel.Plan -> PlanRoute(
                onOpenRoutine = { backStack.add(RoutineKey(it)) },
                onOpenLibrary = { m: Muscle? -> backStack.add(LibraryKey(m?.id)) },
            )
            TopLevel.Assistant -> AssistantRoute(
                onSettings = { backStack.add(SettingsKey(SettingsKey.ASSISTANT)) },
                onChat = { backStack.add(AssistantChatKey) },
                onOpenReport = { backStack.add(ReportKey(it)) },
                onProfile = { backStack.add(ProfileKey) },
                onMemory = { backStack.add(MemoryKey) },
                onSkills = { backStack.add(SkillsKey) },
                onArtifacts = { backStack.add(ArtifactsKey) },
            )
        }
    } }
    entry<ActiveWorkoutKey> {
        WorkoutRoute(
            onPickExercise = { backStack.add(LibraryKey(pick = true)) },
            onRecord = { session, exercise -> backStack.add(RecordKey(session, exercise)) },
            onCheckIn = { kind, session -> backStack.add(CheckInKey(kind, sessionId = session)) },
            onOpenVideo = { nav.openReview() },
            onClose = { if (backStack.lastOrNull() is ActiveWorkoutKey) nav.back() },
            onFinishedWithNote = { session ->
                backStack.removeAll { it is ActiveWorkoutKey }
                backStack.add(CheckInKey(MoodEntryEntity.KIND_POST, sessionId = session))
            },
        )
    }
    // The Diary's own ViewModel: the day opens at once from the records already loaded for the cards.
    entry<DiaryDayKey> { key -> CompositionLocalProvider(LocalViewModelStoreOwner provides tabOwner) {
        DiaryDayRoute(
            date = LocalDate.ofEpochDay(key.epochDay),
            onBack = { if (backStack.lastOrNull() == key) nav.back() },
            onOpenSession = { backStack.add(SessionKey(it)) },
            onEditEntry = { id -> backStack.add(CheckInKey(kind = "", entryId = id)) },
            onOpenVideo = { nav.openReview() },
        )
    } }
    entry<SessionKey> { key -> SessionRoute(id = key.id, onBack = nav::back, onOpenVideo = { nav.openReview() }, onEditEntry = { backStack.add(CheckInKey(kind = "", entryId = it)) }) }
    entry<WeightKey> { WeightRoute(onBack = nav::back) }
    entry<ReviewKey> { key ->
        Column {
            BackHeader(stringResource(R.string.review_title), nav::back)
            ReviewRoute(pickOnStart = key.pick, modifier = Modifier.weight(1f))
        }
    }
    entry<LibraryKey> { key ->
        LibraryRoute(
            initialMuscle = key.muscle?.let(Muscle::fromId),
            pick = key.pick,
            onOpenExercise = { backStack.add(ExerciseKey(it)) },
            onBack = nav::back,
        )
    }
    entry<RecordKey> { key ->
        RecordRoute(sessionId = key.sessionId, exerciseId = key.exerciseId, onDone = nav::back)
    }
    entry<RoutineKey> { key ->
        RoutineRoute(routineId = key.id, onPickExercise = { backStack.add(LibraryKey(pick = true)) }, onBack = nav::back)
    }
    entry<ExerciseKey> { key -> ExerciseDetailRoute(exerciseId = key.id, onBack = nav::back) }
    entry<CheckInKey> { key ->
        CheckInRoute(kind = key.kind, sessionId = key.sessionId, entryId = key.entryId, onDone = nav::back)
    }
    entry<Who5Key> { Who5Route(onDone = nav::back) }
    entry<ReactionKey> { ReactionRoute(onDone = nav::back) }
    entry<AiSettingsKey> { AssistantSettingsRoute(onBack = nav::back) }
    entry<AssistantChatKey> {
        AssistantChatRoute(onBack = nav::back, onSettings = { backStack.add(SettingsKey(SettingsKey.ASSISTANT)) })
    }
    entry<ReportKey> { key -> ReportRoute(id = key.id, onBack = nav::back) }
    entry<ProfileKey> { ProfileRoute(onBack = nav::back) }
    entry<MemoryKey> { MemoryRoute(onBack = nav::back) }
    entry<SkillsKey> { SkillsRoute(onBack = nav::back) }
    entry<ArtifactsKey> { ArtifactsRoute(onBack = nav::back) }
    entry<SettingsKey> { key ->
        SettingsRoute(
            section = key.section,
            onBack = nav::back,
            onConnection = { backStack.add(AiSettingsKey) },
            onProfile = { backStack.add(ProfileKey) },
            onMemory = { backStack.add(MemoryKey) },
        )
    }
    entry<HelpKey> { HelpRoute(onBack = nav::back) }
    entry<AboutKey> { AboutRoute(onBack = nav::back) }
}
