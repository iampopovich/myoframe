package io.github.iampopovich.myoframe.feature.review

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.ui.components.ScreenPlaceholder

@Composable
fun ReviewRoute(modifier: Modifier = Modifier) {
    ReviewScreen(modifier = modifier)
}

@Composable
fun ReviewScreen(modifier: Modifier = Modifier) {
    ScreenPlaceholder(stringResource(R.string.review_placeholder), modifier)
}
