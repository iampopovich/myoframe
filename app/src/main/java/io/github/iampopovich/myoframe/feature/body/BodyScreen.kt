package io.github.iampopovich.myoframe.feature.body

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.ui.components.ScreenPlaceholder

@Composable
fun BodyRoute(modifier: Modifier = Modifier) {
    BodyScreen(modifier = modifier)
}

@Composable
fun BodyScreen(modifier: Modifier = Modifier) {
    ScreenPlaceholder(stringResource(R.string.body_placeholder), modifier)
}
