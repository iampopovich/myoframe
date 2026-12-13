package io.github.iampopovich.myoframe.feature.wellbeing

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.wellbeing.PromptSections

private enum class Send { Copy, Share }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PromptRoute(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: PromptViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf<Send?>(null) }
    var answer by rememberSaveable { mutableStateOf("") }
    var provider by rememberSaveable { mutableStateOf("") }

    Column(modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.wb_prompt_title), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.wb_prompt_hint), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.wb_prompt_period), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 14, 30, 90).forEach { d ->
                    FilterChip(selected = state.days == d, onClick = { viewModel.setDays(d) }, label = { Text(stringResource(R.string.wb_days, d)) })
                }
            }
            Text(stringResource(R.string.wb_prompt_include), style = MaterialTheme.typography.titleSmall)
            val s = state.sections
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionChip(R.string.wb_sec_checkins, s.checkIns) { viewModel.setSections(s.copy(checkIns = it)) }
                SectionChip(R.string.wb_sec_notes, s.notes) { viewModel.setSections(s.copy(notes = it)) }
                SectionChip(R.string.wb_sec_workouts, s.workouts) { viewModel.setSections(s.copy(workouts = it)) }
                SectionChip(R.string.wb_sec_weight, s.bodyWeight) { viewModel.setSections(s.copy(bodyWeight = it)) }
                SectionChip(R.string.wb_sec_who5, s.questionnaires) { viewModel.setSections(s.copy(questionnaires = it)) }
                SectionChip(R.string.wb_sec_reaction, s.reactionTests) { viewModel.setSections(s.copy(reactionTests = it)) }
            }
            OutlinedTextField(
                state.instruction, viewModel::setInstruction, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.wb_prompt_instruction)) }, minLines = 4, maxLines = 10,
            )
            TextButton(onClick = viewModel::resetInstruction) { Text(stringResource(R.string.wb_prompt_reset)) }

            Text(stringResource(R.string.wb_prompt_preview, state.text.length), style = MaterialTheme.typography.titleSmall)
            if (state.building) LinearProgressIndicator(Modifier.fillMaxWidth())
            Card(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Text(
                        state.text,
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                        modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(8.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { confirm = Send.Copy }, enabled = !state.building) { Text(stringResource(R.string.wb_copy)) }
                OutlinedButton(onClick = { confirm = Send.Share }, enabled = !state.building) { Text(stringResource(R.string.export_share)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.wb_answer_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.wb_answer_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(provider, { provider = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.wb_answer_provider)) })
            OutlinedTextField(answer, { answer = it }, Modifier.fillMaxWidth(), minLines = 4, label = { Text(stringResource(R.string.wb_answer)) })
            Button(
                onClick = {
                    viewModel.saveAnswer(provider, answer)
                    answer = ""
                    Toast.makeText(context, R.string.wb_answer_saved, Toast.LENGTH_SHORT).show()
                },
                enabled = answer.isNotBlank(),
                modifier = Modifier.padding(bottom = 24.dp),
            ) { Text(stringResource(R.string.wb_answer_save)) }
        }
    }

    confirm?.let { kind ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.wb_send_title)) },
            text = { Text(stringResource(R.string.wb_send_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    when (kind) {
                        Send.Copy -> copy(context, state.text)
                        Send.Share -> context.startActivity(
                            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, state.text), null),
                        )
                    }
                }) { Text(stringResource(R.string.wb_send_ok)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SectionChip(label: Int, selected: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(selected = selected, onClick = { onChange(!selected) }, label = { Text(stringResource(label)) })
}

/** Copies as sensitive content: Android 13+ hides it from the clipboard preview. */
private fun copy(context: Context, text: String) {
    val clip = ClipData.newPlainText("Myoframe prompt", text)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.wb_copied, Toast.LENGTH_SHORT).show()
}
