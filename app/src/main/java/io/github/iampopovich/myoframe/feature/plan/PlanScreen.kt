package io.github.iampopovich.myoframe.feature.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.ui.components.ScreenPlaceholder

@Composable
fun PlanRoute(modifier: Modifier = Modifier) {
    PlanScreen(modifier = modifier)
}

@Composable
fun PlanScreen(modifier: Modifier = Modifier) {
    ScreenPlaceholder(stringResource(R.string.plan_placeholder), modifier)
}
