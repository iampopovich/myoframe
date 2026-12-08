package io.github.iampopovich.myoframe.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.bodymap.BodyMapPair
import io.github.iampopovich.myoframe.bodymap.BodyMapRepository
import io.github.iampopovich.myoframe.bodymap.RoleColors
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.ui.CatalogLabels
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.catalog.ui.muscleName

@Composable
fun ExerciseDetailRoute(
    exerciseId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExerciseDetailViewModel = hiltViewModel<ExerciseDetailViewModel, ExerciseDetailViewModel.Factory>(
        key = exerciseId,
        creationCallback = { it.create(exerciseId) },
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ExerciseDetailScreen(state, viewModel.bodyMap, onBack, modifier)
}

@Composable
fun ExerciseDetailScreen(
    state: ExerciseDetailUiState,
    bodyMap: BodyMapRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        when (state) {
            ExerciseDetailUiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            ExerciseDetailUiState.NotFound -> Text(stringResource(R.string.exercise_not_found), Modifier.padding(16.dp))
            is ExerciseDetailUiState.Ready -> ExerciseContent(state.exercise, bodyMap)
        }
    }
}

@Composable
private fun ExerciseContent(e: Exercise, bodyMap: BodyMapRepository) {
    val lang = catalogLanguage()
    val idle = MaterialTheme.colorScheme.surfaceVariant
    val colors = RoleColors.of(e.muscles, idle)
    // Wide screens: map on the left, text on the right; narrow: stacked and scrolled together.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val header = @Composable {
            Text(e.name[lang], style = MaterialTheme.typography.headlineSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(stringResource(CatalogLabels.category(e.category))) })
                AssistChip(onClick = {}, label = { Text(stringResource(CatalogLabels.equipment(e.equipment))) })
                AssistChip(onClick = {}, label = { Text(stringResource(CatalogLabels.level(e.level))) })
                if (e.hold) AssistChip(onClick = {}, label = { Text(stringResource(R.string.exercise_hold)) })
            }
        }
        val map = @Composable { m: Modifier, mapModifier: Modifier ->
            Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BodyMapPair(bodyMap, colors, mapModifier)
                Legend()
            }
        }
        val details = @Composable { MuscleList(e); Instructions(e, lang) }
        if (wide) {
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                map(Modifier.weight(1f).fillMaxHeight().padding(bottom = 8.dp), Modifier.weight(1f).fillMaxWidth())
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    header(); details()
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                header(); map(Modifier.fillMaxWidth(), Modifier.fillMaxWidth().widthIn(max = 520.dp)); details()
                Spacer(Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun Legend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LegendItem(RoleColors.Working, stringResource(R.string.legend_working))
        LegendItem(RoleColors.Stretched, stringResource(R.string.legend_stretched))
        LegendItem(RoleColors.WorkingStretched, stringResource(R.string.legend_working_stretched))
        LegendItem(RoleColors.Stabilizer, stringResource(R.string.legend_stabilizer))
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun MuscleList(e: Exercise) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (role in MuscleRole.entries) {
            val list = e.musclesWith(role)
            if (list.isEmpty()) continue
            Text(stringResource(CatalogLabels.role(role)), style = MaterialTheme.typography.titleSmall)
            list.forEach { m ->
                val line = if (role == MuscleRole.STRETCHED) {
                    stringResource(
                        R.string.stretch_direction,
                        muscleName(m.muscle),
                        stringResource(CatalogLabels.joint(m.stretchFrom)),
                        stringResource(CatalogLabels.joint(m.stretchTo)),
                    )
                } else muscleName(m.muscle)
                Text("• $line", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Instructions(e: Exercise, lang: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.exercise_steps), style = MaterialTheme.typography.titleSmall)
        if (!e.instructions.has(lang)) {
            Text(stringResource(R.string.exercise_steps_english), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        e.instructions[lang].forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium) }
    }
}
