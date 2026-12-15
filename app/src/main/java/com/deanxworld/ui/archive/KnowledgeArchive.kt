package com.deanxworld.ui.archive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.usecase.ArtifactUseCase
import com.deanxworld.domain.usecase.CivicView
import com.deanxworld.ui.common.SectionTitle

/**
 * Phase 6A: the unified Knowledge Archive, opened from the Library on the island. One place for
 * the works the Creator decreed (opening the same viewer, with Copy and PDF), the people's
 * recorded breakthroughs, and the lessons Institutional Memory keeps from failed prototypes.
 * Everything is read from what the world already holds; a Digitized Cloud Archive (Phase 6B)
 * only has to change [CivicView.libraryAccess].
 */
@Composable
fun KnowledgeArchive(
    snapshot: WorldSnapshot,
    commands: List<ProphetCommand>,
    onOpenWork: (Long) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val works = remember(commands) {
        commands.filter { it.artifactStatus == ArtifactStatus.READY && it.intent != CommandIntent.REVISE }.sortedByDescending { it.createdAtWorldMs }
    }
    val breakthroughs = remember(snapshot) {
        snapshot.techStates.filter { it.status == TechStatus.UNLOCKED }.sortedByDescending { it.unlockedAtWorldMs ?: 0 }
            .mapNotNull { t -> TechCatalog.byId[t.techId]?.let { it to t.unlockedAtWorldMs } }
    }
    val lessons = remember(snapshot) { snapshot.civic.lessons.sortedByDescending { it.failures } }
    val access = CivicView.libraryAccess(snapshot)
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Knowledge Archive", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(CivicView.library(snapshot).takeUnless { it == "Knowledge Archive" } ?: "Every work, lesson and breakthrough of your people", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onClose) { Text("Close") }
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item { SectionTitle("Works decreed by the Creator · ${works.size}") }
            if (works.isEmpty()) item { Muted("No finished works yet. Ask the Prophet to commission a report or create a poem.") }
            items(works, key = { "w${it.id}" }) { c ->
                Column(Modifier.fillMaxWidth().clickable { onOpenWork(c.id) }.padding(vertical = 8.dp)) {
                    Text(c.subject.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Muted("${ArtifactUseCase.formOf(c).replaceFirstChar { it.uppercase() }} · ${TimeScale.formatWorld(c.completedAtWorldMs ?: c.createdAtWorldMs)} · tap to read, copy or save as PDF")
                }
            }
            item { SectionTitle("Institutional Memory · ${lessons.sumOf { it.failures }.let { if (it == 1) "1 failure" else "$it failures" }} recorded") }
            item {
                Muted(
                    when (access) {
                        com.deanxworld.domain.model.LibraryAccess.GRAND_LIBRARY, com.deanxworld.domain.model.LibraryAccess.DIGITAL_CLOUD ->
                            "Each lesson raises the odds of later prototypes against the same kind of failure. A genuinely new prototype always keeps at least a 7% chance to fail."
                        else -> "Kept on record. Once the people build a Grand Library, these lessons will start guiding new prototypes."
                    },
                )
            }
            if (lessons.isEmpty()) item { Muted("No prototype has failed yet.") }
            items(lessons, key = { "l${it.techId}${it.cause}" }) { l ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text("${TechCatalog.byId[l.techId]?.name ?: l.techId}: ${causeLabel(l.cause)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Muted("${if (l.failures == 1) "once" else "${l.failures} times"} · first ${TimeScale.formatWorld(l.firstWorldMs)} · ${lessonOf(l.cause)}")
                }
            }
            item { SectionTitle("Recorded breakthroughs · ${breakthroughs.size}") }
            items(breakthroughs, key = { "t${it.first.id}" }) { (t, at) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(t.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Muted("Era ${t.era}" + (at?.let { " · ${TimeScale.formatWorld(it)}" } ?: ""))
                }
            }
            item { Spacer(Modifier.size(24.dp)) }
        }
    }
    }
}

@Composable
private fun Muted(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun causeLabel(c: RootCause) = when (c) {
    RootCause.MISSING_SPECIALIST -> "a missing specialist"
    RootCause.SKILL_GAP -> "a skill gap"
    RootCause.TECH_IMMATURITY -> "immature technology"
    RootCause.DESIGN_OVERREACH -> "design overreach"
    RootCause.CHANCE -> "bad luck"
}

private fun lessonOf(c: RootCause) = when (c) {
    RootCause.MISSING_SPECIALIST -> "lesson: bring the right specialist before the trial"
    RootCause.SKILL_GAP -> "lesson: train the team before the trial"
    RootCause.TECH_IMMATURITY -> "lesson: master the era's foundations first"
    RootCause.DESIGN_OVERREACH -> "lesson: keep the design within reach"
    RootCause.CHANCE -> "lesson: test in smaller steps"
}
