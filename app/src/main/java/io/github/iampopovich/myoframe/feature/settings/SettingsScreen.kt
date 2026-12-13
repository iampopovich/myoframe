package io.github.iampopovich.myoframe.feature.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.BuildConfig
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.HelpCard
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun SettingsRoute(modifier: Modifier = Modifier, viewModel: SettingsViewModel = hiltViewModel()) {
    val crashes by viewModel.crashes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var open by remember { mutableStateOf<CrashEntry?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.saveAll(uri) { ok ->
            Toast.makeText(context, if (ok) R.string.crash_saved else R.string.crash_save_failed, Toast.LENGTH_SHORT).show()
        }
    }
    fun share(entry: CrashEntry) {
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", entry.file)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Myoframe crash ${entry.file.nameWithoutExtension}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }

    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 16.dp))
            Text(stringResource(R.string.crash_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.crash_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                OutlinedButton(
                    onClick = { saver.launch("myoframe-crashes-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))}.txt") },
                    enabled = crashes.isNotEmpty(),
                ) { Text(stringResource(R.string.crash_save_all)) }
                OutlinedButton(onClick = { confirmClear = true }, enabled = crashes.isNotEmpty()) { Text(stringResource(R.string.crash_clear)) }
            }
            if (crashes.isEmpty()) Text(stringResource(R.string.crash_none), style = MaterialTheme.typography.bodyMedium)
        }
        items(crashes, key = { it.file.name }) { c ->
            Column(Modifier.fillMaxWidth().clickable { open = c }.padding(vertical = 10.dp)) {
                Text(c.file.nameWithoutExtension.removePrefix("crash_"), style = MaterialTheme.typography.labelLarge)
                Text(c.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            HorizontalDivider()
        }
        item { HelpCard(Modifier.padding(top = 16.dp)) }
        item {
            Text(
                "Myoframe ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
    }

    open?.let { c ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(c.file.nameWithoutExtension, style = MaterialTheme.typography.titleSmall) },
            text = {
                SelectionContainer {
                    Text(
                        c.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { share(c) }) { Text(stringResource(R.string.export_share)) } },
            dismissButton = { TextButton(onClick = { open = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.crash_clear_q)) },
            confirmButton = { TextButton(onClick = { confirmClear = false; viewModel.clear() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
