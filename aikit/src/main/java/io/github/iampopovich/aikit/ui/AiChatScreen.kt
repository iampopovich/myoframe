package io.github.iampopovich.aikit.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.aikit.R
import io.github.iampopovich.aikit.core.ChatMessage
import io.github.iampopovich.aikit.core.ChatStatus

/** Whether the host offers its data to the chat: the toggle label and the consent items come from the host. */
public sealed interface ChatContextOptions {
    public data object None : ChatContextOptions
    public class Toggle(
        public val label: String,
        /** What is sent, in plain words, for the consent dialog. */
        public val consentItems: List<String>,
        /** Empty-chat hint when the data is on. */
        public val hintWithData: String? = null,
    ) : ChatContextOptions
}

/**
 * Chat with streaming Markdown answers, Stop, errors with Retry, "new chat", a "use my data" toggle with a
 * consent dialog per provider. State lives in [controller] (host singleton), so it survives navigation.
 */
@Composable
public fun AiChatScreen(
    controller: AiChatController,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    title: String = stringResource(R.string.aikit_chat_title),
    context: ChatContextOptions = ChatContextOptions.None,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    // Back from the settings: the provider may have changed.
    LifecycleResumeEffect(controller) {
        controller.refresh()
        onPauseOrDispose { }
    }
    var input by rememberSaveable { mutableStateOf("") }
    var confirmNew by rememberSaveable { mutableStateOf(false) }
    val toggle = context as? ChatContextOptions.Toggle
    state.consent?.let { provider ->
        AiConsentDialog(
            provider = provider,
            items = toggle?.consentItems.orEmpty(),
            onAccept = controller::acceptConsent,
            onCancel = controller::cancelConsent,
            onDecline = controller::declineConsent,
        )
    }
    LaunchedEffect(state.draft) {
        state.draft?.let {
            input = it
            controller.draftConsumed()
        }
    }
    val listState = rememberLazyListState()
    val lastLength = state.messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(state.messages.size, lastLength, state.error, state.streaming) {
        val count = listState.layoutInfo.totalItemsCount
        // A large offset is clamped to the end: the bottom of the growing answer stays visible.
        if (count > 0) listState.scrollToItem(count - 1, Int.MAX_VALUE)
    }
    Column(modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(end = 4.dp, start = if (onBack == null) 16.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.aikit_back)) }
            }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { confirmNew = true }, enabled = state.messages.isNotEmpty() && !state.streaming) {
                Icon(Icons.Outlined.AddComment, contentDescription = stringResource(R.string.aikit_new_dialog))
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.aikit_settings_title))
            }
        }
        if (confirmNew) {
            AlertDialog(
                onDismissRequest = { confirmNew = false },
                title = { Text(stringResource(R.string.aikit_new_dialog_title)) },
                text = { Text(stringResource(R.string.aikit_new_dialog_text)) },
                confirmButton = { TextButton(onClick = { confirmNew = false; controller.newDialog() }) { Text(stringResource(R.string.aikit_new_dialog)) } },
                dismissButton = { TextButton(onClick = { confirmNew = false }) { Text(stringResource(R.string.aikit_cancel)) } },
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (toggle != null) {
                // The whole row is one touch target; the label is read together with the switch.
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = state.useContext, enabled = !state.streaming, role = Role.Switch, onValueChange = controller::setUseContext),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(toggle.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = state.useContext, onCheckedChange = null, enabled = !state.streaming)
                }
            }
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.loaded && state.messages.isEmpty() && state.error == null) {
                    item {
                        val hint = if (state.provider == null) stringResource(R.string.aikit_chat_not_configured)
                        else if (toggle != null && state.useContext && toggle.hintWithData != null) toggle.hintWithData
                        else stringResource(R.string.aikit_chat_empty)
                        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
                itemsIndexed(state.messages) { index, message ->
                    val last = index == state.messages.lastIndex
                    when {
                        message.role == ChatMessage.Role.USER -> UserBubble(message.text)
                        else -> Column(Modifier.fillMaxWidth()) {
                            state.notes[index]?.let { note ->
                                Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                            }
                            if (last && state.awaitingFirstToken) TypingIndicator(state.status)
                            else AiMarkdown(message.text, streaming = state.streaming && last)
                            if (state.stoppedIndex == index) {
                                Text(stringResource(R.string.aikit_answer_stopped), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                state.error?.let { error ->
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(aiErrorMessage(error), color = MaterialTheme.colorScheme.error)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.canRetry) OutlinedButton(onClick = controller::retry) { Text(stringResource(R.string.aikit_retry)) }
                                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.aikit_setup)) }
                            }
                        }
                    }
                }
            }
            ChatComposer(
                value = input,
                onValueChange = { input = it },
                streaming = state.streaming,
                onSend = {
                    controller.send(input)
                    input = ""
                },
                onStop = controller::stop,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
        }
    }
}

/** User question: a tonal bubble on the right, plain text. */
@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/** Typing indicator until the first chunk: three pulsing dots, plus a status text if any. */
@Composable
internal fun TypingIndicator(status: ChatStatus? = null) {
    val text = when (status) {
        ChatStatus.CollectingData -> stringResource(R.string.aikit_status_collecting)
        null -> null
    }
    val typing = stringResource(R.string.aikit_typing)
    val transition = rememberInfiniteTransition(label = "typing")
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 12.dp).semantics { contentDescription = text ?: typing },
    ) {
        repeat(3) { i ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(600, delayMillis = i * 150), RepeatMode.Reverse),
                label = "dot$i",
            )
            Box(Modifier.size(8.dp).alpha(alpha).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
        }
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * Material 3 chat input: one surfaceContainerHigh pill with a borderless field (up to 6 lines) and a round
 * button; empty field = Send disabled; while streaming the same button is Stop.
 */
@Composable
private fun ChatComposer(value: String, onValueChange: (String) -> Unit, streaming: Boolean, onSend: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = textStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                maxLines = 6,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(stringResource(R.string.aikit_input_hint), style = textStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    }
                },
            )
            if (streaming) {
                FilledTonalIconButton(onClick = onStop) { Icon(Icons.Filled.Stop, contentDescription = stringResource(R.string.aikit_stop)) }
            } else {
                FilledIconButton(onClick = onSend, enabled = value.isNotBlank()) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = stringResource(R.string.aikit_send))
                }
            }
        }
    }
}
