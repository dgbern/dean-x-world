package com.deanxworld.ui.main

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.model.ChatRole
import com.deanxworld.domain.model.ProphetMessage

/** Phase 5.2: the conversation with the Prophet, in a sheet that slides up over the island. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProphetChatSheet(
    messages: List<ProphetMessage>,
    listening: Boolean,
    onSend: (String) -> Unit,
    onOpenWork: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val actions = com.deanxworld.ui.export.rememberDeliverableActions()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).imePadding().navigationBarsPadding()) {
            Text(
                "The Prophet",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                "Talk naturally, in English, Filipino or Taglish. Ask how the people are, or wish for something.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
            val list = rememberLazyListState()
            LaunchedEffect(messages.size, listening) {
                val n = messages.size + (if (listening) 1 else 0) + 1
                list.animateScrollToItem(maxOf(0, n - 1))
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                state = list,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    if (messages.isEmpty()) {
                        Bubble(
                            ProphetMessage(role = ChatRole.PROPHET, text = "Welcome, Creator. I am listening. Ask me anything about the people, or tell me what you wish for the island.", createdAtWorldMs = 0, createdAtRealMs = 0),
                            onOpenWork,
                        )
                    } else {
                        Spacer(Modifier.size(4.dp))
                    }
                }
                items(messages, key = { it.id }) { Bubble(it, onOpenWork, actions) }
                if (listening) item { Listening() }
            }
            ChatInput(listening, onSend, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun Bubble(m: ProphetMessage, onOpenWork: (Long) -> Unit, actions: com.deanxworld.ui.export.DeliverableActions? = null) {
    val mine = m.role == ChatRole.CREATOR
    val body = m.body
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = if (body != null) 360.dp else 300.dp)
                .background(
                    if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(m.text, style = MaterialTheme.typography.bodyMedium)
            // Phase 5.3: a direct research answer: the clean deliverable, apart from the Prophet's words above.
            if (body != null) {
                Column(
                    Modifier.padding(top = 8.dp).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        com.deanxworld.ui.export.MarkdownText(body)
                    }
                }
            }
            if (!mine) {
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    m.source?.let { SourceBadge(it) }
                    actionLabel(m.actionType)?.let {
                        Spacer(Modifier.width(6.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                    if (actions != null && body == null) {
                        Spacer(Modifier.weight(1f, fill = false).width(8.dp))
                        Text(
                            "Copy", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp).clickable { actions.copy(m.text) }.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
                if (actions != null && body != null) {
                    com.deanxworld.ui.export.DeliverableButtons(
                        actions, body,
                        com.deanxworld.ui.export.MarkdownPdf.Doc(m.title ?: "The Prophet's answer", body,
                            "Dean x World · ${com.deanxworld.domain.engine.TimeScale.formatWorld(m.createdAtWorldMs)}"),
                    )
                }
            }
        }
    }
}

fun actionLabel(type: String?): String? = when (type) {
    "REMODEL" -> "Remodel started"
    "BEAUTIFY" -> "Beautify decree started"
    "BUILD" -> "Construction started"
    "RESEARCH" -> "Research decreed"
    "CREATE" -> "Work commissioned"
    "REVISE" -> "Revision started"
    "COMMISSION" -> "Commission started"
    "ANSWER" -> "Research answer"
    else -> null
}

/** A tiny pill: where the reply came from. */
@Composable
fun SourceBadge(source: String) {
    val gemini = source == "GEMINI"
    Text(
        if (gemini) "Gemini" else "Offline",
        style = MaterialTheme.typography.labelSmall,
        color = if (gemini) Color(0xFF1B4F9C) else Color(0xFF5E6773),
        modifier = Modifier
            .background(if (gemini) Color(0xFFDCE8FB) else Color(0xFFE6E8EB), RoundedCornerShape(6.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** "The Prophet is listening..." with three breathing dots. */
@Composable
fun Listening(modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "listening")
    Row(modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("The Prophet is listening", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        for (i in 0 until 3) {
            val a by pulse.animateFloat(
                0.2f, 1f,
                infiniteRepeatable(tween(600, delayMillis = i * 200), RepeatMode.Reverse), label = "dot$i",
            )
            Box(Modifier.padding(horizontal = 1.5.dp).size(5.dp).alpha(a).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
        }
    }
}

@Composable
fun ChatInput(listening: Boolean, onSend: (String) -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    var text by rememberSaveable { mutableStateOf("") }
    fun send() {
        if (text.isNotBlank() && !listening) {
            onSend(text.trim())
            text = ""
        }
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        leading?.invoke()
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f),
            placeholder = { Text("Talk to the Prophet…") },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
        )
        Spacer(Modifier.width(6.dp))
        IconButton(onClick = { send() }, enabled = text.isNotBlank() && !listening) {
            Icon(Icons.AutoMirrored.Filled.Send, "Send to the Prophet")
        }
    }
}
