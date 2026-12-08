package io.github.iampopovich.myoframe.feature.workout

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.ui.components.ScreenPlaceholder

@Composable
fun WorkoutRoute(modifier: Modifier = Modifier) {
    WorkoutScreen(modifier = modifier)
}

@Composable
fun WorkoutScreen(modifier: Modifier = Modifier) {
    ScreenPlaceholder(stringResource(R.string.workout_placeholder), modifier)
}
