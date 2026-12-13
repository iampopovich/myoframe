package io.github.iampopovich.myoframe.feature.body

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.bodymap.BodyMapPair
import io.github.iampopovich.myoframe.bodymap.BodyMapRepository
import io.github.iampopovich.myoframe.bodymap.RoleColors
import io.github.iampopovich.myoframe.catalog.model.Muscle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun BodyRoute(
    onOpenLibrary: (Muscle?) -> Unit,
    onOpenWellbeing: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: BodyViewModel = hiltViewModel(),
) {
    val weekly by viewModel.weeklySets.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val json = viewModel.exportJson()
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } }
            Toast.makeText(context, R.string.export_done, Toast.LENGTH_SHORT).show()
        }
    }
    BodyScreen(
        bodyMap = viewModel.bodyMap,
        weeklySets = weekly,
        onOpenLibrary = onOpenLibrary,
        onExport = { exporter.launch("myoframe-export-${LocalDate.now()}.json") },
        onOpenWellbeing = onOpenWellbeing,
        modifier = modifier,
    )
}

/** Body map coloured by weekly sets; tapping a muscle opens the library filtered by it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BodyScreen(
    bodyMap: BodyMapRepository,
    weeklySets: Map<Muscle, Float>,
    onOpenLibrary: (Muscle?) -> Unit,
    onExport: () -> Unit,
    onOpenWellbeing: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val idle = MaterialTheme.colorScheme.surfaceVariant
    // 10+ sets a week is the usual hypertrophy target: full colour from there.
    val colors = weeklySets.mapValues { (_, sets) -> lerp(idle, RoleColors.Working, (0.25f + 0.75f * (sets / 10f)).coerceAtMost(1f)) }
    Column(
        modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(if (weeklySets.isEmpty()) R.string.body_tap_hint else R.string.body_balance_hint),
            style = MaterialTheme.typography.bodyMedium,
        )
        BodyMapPair(bodyMap, colors, Modifier.weight(1f), onMuscleTap = { onOpenLibrary(it) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Button(onClick = { onOpenLibrary(null) }) {
                Icon(Icons.Outlined.Search, null)
                Text(stringResource(R.string.open_library), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = onExport) {
                Icon(Icons.Outlined.FileDownload, null)
                Text(stringResource(R.string.export_data), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = onOpenWellbeing) {
                Icon(Icons.Outlined.SelfImprovement, null)
                Text(stringResource(R.string.wb_title), Modifier.padding(start = 8.dp))
            }
        }
    }
}
