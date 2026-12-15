package com.deanxworld.ui.projects

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.ui.common.Tag

/** Full-screen reader for a decree's finished work: every version, and the Revise action. */
@Composable
fun WorkViewer(
    command: ProphetCommand,
    artifacts: List<Artifact>,
    revisionActive: ProphetCommand?,
    onRevise: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // A full-screen layer in the activity (not a Dialog), so the activity's adjustResize and
    // window insets keep the critique field and its button above the keyboard and nav bar.
    BackHandler(onBack = onClose)
    val actions = com.deanxworld.ui.export.rememberDeliverableActions()
    run {
        Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            var selected by rememberSaveable(command.id) { mutableIntStateOf(-1) }
            LaunchedEffect(artifacts.size) { selected = artifacts.lastIndex }
            val art = artifacts.getOrNull(selected) ?: artifacts.lastOrNull()
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(art?.title ?: command.subject, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("\"${command.text}\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = onClose) { Text("Close") }
                }
                if (artifacts.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        artifacts.forEachIndexed { i, a ->
                            FilterChip(selected = art?.id == a.id, onClick = { selected = i }, label = { Text("v${a.version}") })
                        }
                    }
                }
                if (art != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        Tag(if (art.source == "GEMINI") "Gemini" else "Offline", if (art.source == "GEMINI") Color(0xFF0090FF) else Color(0xFF8B8D98))
                        Tag("v${art.version} · ${TimeScale.formatWorld(art.createdAtWorldMs)}", MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // Phase 5.3: copy the clean work, or export it as a PDF.
                    com.deanxworld.ui.export.DeliverableButtons(
                        actions, art.content,
                        com.deanxworld.ui.export.MarkdownPdf.Doc(art.title, pdfMarkdown(art), "Dean x World · ${TimeScale.formatWorld(art.createdAtWorldMs)} · v${art.version}"),
                    )
                    art.critique?.let {
                        Text("Your critique: \"$it\"", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    when {
                        art != null && art.format == ArtifactFormat.MARKDOWN -> SelectionContainer {
                            Column {
                                art.intro?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                                }
                                com.deanxworld.ui.export.MarkdownText(art.content, base = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        art != null -> SelectionContainer {
                            Text(
                                art.content,
                                style = if (art.format == ArtifactFormat.CODE)
                                    MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                else MaterialTheme.typography.bodyLarge,
                                modifier = if (art.format == ArtifactFormat.CODE) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
                            )
                        }
                        command.artifactStatus == ArtifactStatus.PENDING -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.size(10.dp))
                            Text("The Prophet is writing the finished work…")
                        }
                        else -> Text("Nothing written yet.")
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                when {
                    revisionActive != null -> Text(
                        "Revision under way: \"${revisionActive.text}\". The people are reworking it; the new version appears here when they finish.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    command.status == CommandStatus.COMPLETED && command.artifactStatus == ArtifactStatus.READY -> {
                        var critique by rememberSaveable(command.id) { mutableStateOf("") }
                        OutlinedTextField(
                            value = critique, onValueChange = { critique = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Revise: what should change?") },
                            placeholder = { Text("Too simple, make it 5 stanzas and deeper") },
                            minLines = 2, maxLines = 4,
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                            Button(onClick = { onRevise(critique); critique = "" }, enabled = critique.isNotBlank()) { Text("Decree revision") }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

/** The work as Markdown for the PDF: deliverables already are; poems keep their line breaks; code becomes one block. */
internal fun pdfMarkdown(a: Artifact): String = when (a.format) {
    ArtifactFormat.MARKDOWN -> a.content
    ArtifactFormat.CODE -> "```\n${a.content}\n```"
    ArtifactFormat.VERSE -> a.content.lines().joinToString("\n") { if (it.isBlank()) "" else it.trimEnd() + "  " }
    ArtifactFormat.PROSE -> a.content
}
