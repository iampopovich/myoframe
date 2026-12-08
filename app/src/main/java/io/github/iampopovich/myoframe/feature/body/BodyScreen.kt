package io.github.iampopovich.myoframe.feature.body

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.bodymap.BodyMapPair
import io.github.iampopovich.myoframe.bodymap.BodyMapRepository
import io.github.iampopovich.myoframe.catalog.model.Muscle

@Composable
fun BodyRoute(
    onOpenLibrary: (Muscle?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BodyViewModel = hiltViewModel(),
) {
    BodyScreen(viewModel.bodyMap, onOpenLibrary, modifier)
}

/** Body map; tapping a muscle opens the library filtered by it. */
@Composable
fun BodyScreen(bodyMap: BodyMapRepository, onOpenLibrary: (Muscle?) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.body_tap_hint), style = MaterialTheme.typography.bodyMedium)
        BodyMapPair(bodyMap, emptyMap(), Modifier.weight(1f), onMuscleTap = { onOpenLibrary(it) })
        Button(onClick = { onOpenLibrary(null) }) {
            Icon(Icons.Outlined.Search, null)
            Text(stringResource(R.string.open_library), Modifier.padding(start = 8.dp))
        }
    }
}
