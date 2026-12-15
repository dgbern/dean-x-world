package com.deanxworld.ui.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.usecase.DigestUseCase
import com.deanxworld.ui.common.SectionTitle
import com.deanxworld.ui.common.Tag

private val DECREE = Color(0xFFE5A000)

@Composable
fun ProjectsTab(
    s: WorldSnapshot,
    commands: List<ProphetCommand>,
    preferences: List<DivinePreference> = emptyList(),
    onOpenWork: (Long) -> Unit = {},
    onForgetPreference: (Long) -> Unit = {},
) {
    val teams = remember(s) { s.assignments.groupingBy { it.projectId }.eachCount() }
    val active = remember(s) {
        s.projects.filter { it.status == ProjectStatus.ACTIVE }
            .sortedWith(compareByDescending<Project> { it.priority }.thenBy { it.kind == ProjectKind.ARCHIVE }.thenBy { it.id })
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item { SectionTitle("Active · ${active.size}") }
        items(active, key = { it.id }) { ProjectItem(it, teams[it.id] ?: 0) }
        item { SectionTitle("Your decrees") }
        if (commands.isEmpty()) item {
            Text(
                "No decrees yet. Use the bar below: \"Research steam power\", \"Build a sanctuary\" or \"Write a poem about the stars\".",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(commands.filter { it.intent != CommandIntent.REVISE }, key = { "c${it.id}" }) { c ->
            CommandItem(s, c, commands.firstOrNull { it.parentCommandId == c.id && it.status == CommandStatus.ACTIVE }, onOpenWork)
        }
        item {
            SectionTitle("The Creator's taste")
            if (preferences.isEmpty()) Text(
                "Nothing learned yet. Revise a finished work and the people will remember what you prefer.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(preferences, key = { "p${it.id}" }) { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("• ${p.rule}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { onForgetPreference(p.id) }) { Text("Forget") }
            }
        }
        item { Text("", Modifier.padding(12.dp)) }
    }
}

@Composable
private fun ProjectItem(p: Project, team: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(p.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (p.origin == ProjectOrigin.USER_COMMAND || p.priority > 0) Tag("Decree", DECREE)
            if (p.kind == ProjectKind.PROTOTYPE && p.attempt > 1) Tag("Attempt ${p.attempt}", MaterialTheme.colorScheme.tertiary)
        }
        if (p.kind == ProjectKind.ARCHIVE) {
            Text("Ongoing · $team archivists", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val pct = if (p.workRequired > 0) p.workDone.toFloat() / p.workRequired else 0f
            LinearProgressIndicator(progress = { pct.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            val extra = p.lastRootCause?.let { " · last failure: ${it.name.lowercase().replace('_', ' ')}" }.orEmpty()
            Text(
                "${(pct * 100).toInt()}% · $team at work$extra",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CommandItem(s: WorldSnapshot, c: ProphetCommand, revision: ProphetCommand?, onOpenWork: (Long) -> Unit) {
    val openable = c.status == CommandStatus.COMPLETED && c.artifactStatus != ArtifactStatus.NONE
    Column(Modifier.fillMaxWidth().clickable(enabled = openable) { onOpenWork(c.id) }.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("\"${c.text}\"", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            when {
                revision != null -> Tag("Revising ${DigestUseCase.progress(s, revision).progressPct}%", DECREE)
                c.status == CommandStatus.ACTIVE -> Tag("${DigestUseCase.progress(s, c).progressPct}%", DECREE)
                c.status == CommandStatus.COMPLETED && c.artifactStatus == ArtifactStatus.PENDING -> Tag("Writing…", Color(0xFF0090FF))
                c.status == CommandStatus.COMPLETED -> Tag("Fulfilled", Color(0xFF30A46C))
                else -> Tag("Not understood", MaterialTheme.colorScheme.error)
            }
        }
        val detail = when (c.status) {
            CommandStatus.ACTIVE -> DigestUseCase.progress(s, c).note
            CommandStatus.COMPLETED -> "Fulfilled ${TimeScale.formatWorld(c.completedAtWorldMs ?: c.createdAtWorldMs)}" +
                if (openable) " · tap to read" else ""
            CommandStatus.REJECTED -> c.prophetReply
        }
        Text("${TimeScale.formatWorld(c.createdAtWorldMs)} · $detail", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (c.artifactStatus == ArtifactStatus.READY && c.artifact != null) {
            Text(
                c.artifact.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(90),
                Modifier.padding(top = 4.dp, start = 8.dp),
                style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, maxLines = 1,
            )
        }
    }
}
