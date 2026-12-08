package io.github.iampopovich.myoframe.navigation

import androidx.compose.foundation.layout.padding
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
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.iampopovich.myoframe.feature.body.BodyRoute
import io.github.iampopovich.myoframe.feature.plan.PlanRoute
import io.github.iampopovich.myoframe.feature.review.ReviewRoute
import io.github.iampopovich.myoframe.feature.today.TodayRoute
import io.github.iampopovich.myoframe.feature.workout.WorkoutRoute

/**
 * App shell: bottom bar + NavDisplay. It knows only destinations, never a feature's state:
 * every feature is entered through its stateless-for-the-caller Route.
 */
@Composable
fun MyoframeNavHost(modifier: Modifier = Modifier, shell: ShellViewModel = hiltViewModel()) {
    val backStack = rememberNavBackStack(TopLevel.Today)
    val current = backStack.lastOrNull() as? TopLevel ?: TopLevel.Today

    fun open(dest: TopLevel) {
        if (dest == current) return
        // Top-level switch: keep a flat stack [Today, dest] so Back returns to Today.
        backStack.clear()
        backStack.add(TopLevel.Today)
        if (dest != TopLevel.Today) backStack.add(dest)
    }

    val hasIncomingVideo by shell.hasIncomingVideo.collectAsStateWithLifecycle()
    LaunchedEffect(hasIncomingVideo) { if (hasIncomingVideo) open(TopLevel.Review) }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            NavigationBar {
                TopLevel.entries.forEach { dest ->
                    NavigationBarItem(
                        selected = dest == current,
                        onClick = { open(dest) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        label = { Text(stringResource(dest.label)) },
                    )
                }
            }
        },
    ) { padding ->
        NavDisplay(
            backStack = backStack,
            modifier = Modifier.padding(padding),
            onBack = { backStack.removeLastOrNull() },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                entry<TopLevel> { key ->
                    when (key) {
                        TopLevel.Today -> TodayRoute()
                        TopLevel.Workout -> WorkoutRoute()
                        TopLevel.Review -> ReviewRoute()
                        TopLevel.Plan -> PlanRoute()
                        TopLevel.Body -> BodyRoute()
                    }
                }
            },
        )
    }
}
