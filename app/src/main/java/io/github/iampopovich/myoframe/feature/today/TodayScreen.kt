package io.github.iampopovich.myoframe.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.ui.components.ScreenPlaceholder

@Composable
fun TodayRoute(modifier: Modifier = Modifier) {
    TodayScreen(modifier = modifier)
}

@Composable
fun TodayScreen(modifier: Modifier = Modifier) {
    ScreenPlaceholder(stringResource(R.string.today_placeholder), modifier)
}
