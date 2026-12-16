package io.github.iampopovich.myoframe.feature.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import io.github.iampopovich.myoframe.settings.AppLanguage
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.iampopovich.aikit.ui.AiConsentList
import io.github.iampopovich.aikit.ui.aiProviderTitle
import io.github.iampopovich.myoframe.BuildConfig
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.feature.wellbeing.HelpCard
import io.github.iampopovich.myoframe.navigation.SettingsKey
import io.github.iampopovich.myoframe.ui.components.SectionHeader
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * App settings (not a tab: reached from the overflow menu of every top-level screen, per the Android
 * settings pattern). A ListItem list with section headers: Assistant, Privacy, Data. [section] scrolls
 * to one section (contextual deep link).
 */
@Composable
fun SettingsRoute(
    section: String?,
    onBack: () -> Unit,
    onConnection: () -> Unit,
    onProfile: () -> Unit = {},
    onMemory: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val wellbeingInExport by viewModel.wellbeingInExport.collectAsStateWithLifecycle()
    val exportState by viewModel.export.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val list = rememberLazyListState()
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.exportTo(uri)
    }
    LaunchedEffect(exportState) {
        when (exportState) {
            SettingsViewModel.ExportState.Done -> Toast.makeText(context, R.string.export_done, Toast.LENGTH_SHORT).show()
            SettingsViewModel.ExportState.Failed -> Toast.makeText(context, R.string.crash_save_failed, Toast.LENGTH_SHORT).show()
            else -> return@LaunchedEffect
        }
        viewModel.exportShown()
    }
    LaunchedEffect(section) {
        SECTION_INDEX[section]?.let { list.scrollToItem(it) }
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.menu_settings), onBack)
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            // Item order must match SECTION_INDEX.
            item(key = SettingsKey.ASSISTANT) { SectionHeader(stringResource(R.string.settings_assistant)) }
            item {
                val summary = connection?.takeIf { it.model.isNotBlank() }?.let { "${aiProviderTitle(it.provider)} · ${it.model}" }
                    ?: stringResource(R.string.settings_not_connected)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.as_settings)) },
                    supportingContent = { Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Icon(Icons.Outlined.SmartToy, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onConnection),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.profile_title)) },
                    supportingContent = { Text(stringResource(R.string.profile_entry_hint)) },
                    leadingContent = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onProfile),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(io.github.iampopovich.aikit.R.string.aikit_memory_title)) },
                    supportingContent = { Text(stringResource(R.string.memory_entry_hint)) },
                    leadingContent = { Icon(Icons.Outlined.Psychology, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onMemory),
                )
            }
            item { AiConsentList(viewModel.kit) }
            item { HorizontalDivider() }
            item(key = SettingsKey.PRIVACY) { SectionHeader(stringResource(R.string.settings_privacy)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_wellbeing_export)) },
                    supportingContent = { Text(stringResource(R.string.settings_wellbeing_export_hint)) },
                    trailingContent = { Switch(checked = wellbeingInExport, onCheckedChange = viewModel::setWellbeingInExport) },
                    modifier = Modifier.clickable { viewModel.setWellbeingInExport(!wellbeingInExport) },
                )
            }
            item { HorizontalDivider() }
            item(key = SettingsKey.DATA) { SectionHeader(stringResource(R.string.settings_data)) }
            item {
                val running = exportState == SettingsViewModel.ExportState.Running
                ListItem(
                    headlineContent = { Text(stringResource(if (running) R.string.export_running_data else R.string.export_data)) },
                    supportingContent = {
                        if (running) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                        } else {
                            Text(stringResource(if (wellbeingInExport) R.string.settings_export_hint_with else R.string.settings_export_hint_without))
                        }
                    },
                    leadingContent = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                    trailingContent = if (running) {
                        { TextButton(onClick = viewModel::cancelExport) { Text(stringResource(R.string.cancel)) } }
                    } else {
                        null
                    },
                    modifier = Modifier.clickable(enabled = !running) { exporter.launch("myoframe-export-${LocalDate.now()}.json") },
                )
            }
            item { HorizontalDivider() }
            item(key = SettingsKey.LANGUAGE) { SectionHeader(stringResource(R.string.settings_language)) }
            item { LanguagePicker() }
        }
    }
}

/**
 * Android settings "list preference": one row with the current language as supporting text; tapping it
 * opens a dialog with a scrollable radio list (System default first) and Cancel. Choosing applies at once
 * and closes; AppCompat recreates the activity in the chosen language. Fits any number of languages.
 */
@Composable
private fun LanguagePicker() {
    var current by remember { mutableStateOf(AppLanguage.current()) }
    var open by rememberSaveable { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_language)) },
        supportingContent = { Text(stringResource(current.label)) },
        leadingContent = { Icon(Icons.Outlined.Language, contentDescription = null) },
        modifier = Modifier.clickable { open = true },
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    AppLanguage.entries.forEach { language ->
                        ListItem(
                            headlineContent = { Text(stringResource(language.label)) },
                            leadingContent = { RadioButton(selected = language == current, onClick = null) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.selectable(selected = language == current, role = Role.RadioButton) {
                                open = false
                                if (language != current) {
                                    current = language
                                    AppLanguage.set(language)
                                }
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Index of each section header in the settings list. */
private val SECTION_INDEX = mapOf(SettingsKey.ASSISTANT to 0, SettingsKey.PRIVACY to 6, SettingsKey.DATA to 9, SettingsKey.LANGUAGE to 12)

/** Help & feedback: where to get help, and the local crash log (nothing is sent anywhere). */
@Composable
fun HelpRoute(onBack: () -> Unit, viewModel: CrashLogViewModel = hiltViewModel()) {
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

    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.menu_help), onBack)
        LazyColumn(Modifier.fillMaxSize()) {
            item { HelpCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            item { SectionHeader(stringResource(R.string.crash_title)) }
            item { ListItem(headlineContent = { Text(stringResource(R.string.crash_hint)) }) }
            if (crashes.isEmpty()) {
                item { ListItem(headlineContent = { Text(stringResource(R.string.crash_none)) }) }
            } else {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.crash_save_all)) },
                        leadingContent = { Icon(Icons.Outlined.Save, contentDescription = null) },
                        modifier = Modifier.clickable {
                            saver.launch("myoframe-crashes-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))}.txt")
                        },
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.crash_clear)) },
                        leadingContent = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
                        modifier = Modifier.clickable { confirmClear = true },
                    )
                }
            }
            items(crashes, key = { it.file.name }) { c ->
                ListItem(
                    headlineContent = { Text(c.file.nameWithoutExtension.removePrefix("crash_")) },
                    supportingContent = { Text(c.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Icon(Icons.Outlined.BugReport, contentDescription = null) },
                    modifier = Modifier.clickable { open = c },
                )
            }
        }
    }

    open?.let { c ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(c.file.nameWithoutExtension) },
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

/** Third-party code and data in the app; names and licences are proper nouns, not translated. */
private val NOTICES = listOf(
    "AndroidX, Jetpack Compose, Navigation 3, Room, WorkManager, CameraX, DataStore" to "Apache-2.0",
    "Media3 (ExoPlayer, Transformer)" to "Apache-2.0",
    "Kotlin, kotlinx.coroutines, kotlinx.serialization" to "Apache-2.0",
    "Dagger / Hilt" to "Apache-2.0",
    "MediaPipe Tasks Vision, Pose Landmarker model" to "Apache-2.0",
    "Koog (JetBrains)" to "Apache-2.0",
    "Ktor, OkHttp" to "Apache-2.0",
    "OpenTelemetry Java" to "Apache-2.0",
    "multiplatform-markdown-renderer (Mike Penz)" to "Apache-2.0",
    "free-exercise-db (yuhonas)" to "Unlicense",
    "MuscleMap body paths (Melih Colpan)" to "MIT",
)

/** About: version, the app's licence and the third-party notices, as a ListItem list. */
@Composable
fun AboutRoute(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.menu_about), onBack)
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.app_name)) },
                    supportingContent = { Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) },
                    leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("GPL-3.0-or-later") },
                    supportingContent = { Text(stringResource(R.string.about_licence)) },
                    leadingContent = { Icon(Icons.Outlined.Gavel, contentDescription = null) },
                )
            }
            item { HorizontalDivider() }
            item { SectionHeader(stringResource(R.string.about_third_party)) }
            items(NOTICES) { (name, licence) ->
                ListItem(headlineContent = { Text(name) }, supportingContent = { Text(licence) })
            }
        }
    }
}
