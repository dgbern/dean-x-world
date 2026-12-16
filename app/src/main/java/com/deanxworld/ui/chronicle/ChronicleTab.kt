package com.deanxworld.ui.chronicle

import androidx.compose.foundation.background

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.usecase.BulletinUseCase
import com.deanxworld.domain.usecase.CultureView
import com.deanxworld.domain.usecase.FrontierPaperUseCase
import com.deanxworld.ui.export.DeliverableButtons
import com.deanxworld.ui.export.MarkdownPdf
import com.deanxworld.ui.export.MarkdownText
import com.deanxworld.ui.export.rememberDeliverableActions
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.SimEventType.*

private enum class Filter(val label: String, val types: Set<SimEventType>?) {
    ALL("All", null),
    DECREES("Decrees", setOf(COMMAND_ISSUED, COMMAND_COMPLETED)),
    DISCOVERIES("Discoveries", setOf(TECH_UNLOCKED, ERA_ADVANCED)),
    PEOPLE("People", setOf(SPECIALIST_SEEDED, CITIZEN_UPSKILLED, NEED_RAISED, CITIZEN_LEVEL_UP)),
    TRIALS("Trials", setOf(PROTOTYPE_SUCCEEDED, PROTOTYPE_FAILED)),
    // Phase 7
    CULTURE("Festivals & voyages", setOf(FESTIVAL, EXPEDITION_DEPARTED, EXPEDITION_RETURNED)),
    NEWS("News", emptySet()),
}

/** The world's history, newest first. Routine project-start and catch-up lines are left to the dev screen. */
@Composable
fun ChronicleTab(
    events: List<SimEvent>,
    snapshot: WorldSnapshot? = null,
    expandBulletin: suspend (CultureView.Bulletin) -> BulletinUseCase.Article? = { null },
) {
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val shown = events.filter { e ->
        filter.types?.contains(e.type) ?: (e.type != PROJECT_STARTED && e.type != CATCH_UP)
    }
    // Phase 7: once the people print (or broadcast) news, each month's issue is composed locally from these events.
    val press = snapshot?.let { CultureView.pressSince(it) } != null
    val bulletins = remember(events, press) { if (snapshot != null && press) CultureView.bulletins(snapshot, events) else emptyList() }
    var open by remember { mutableStateOf<CultureView.Bulletin?>(null) }
    open?.let { b -> BulletinSheet(b, expandBulletin) { open = null } }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Filter.entries.filter { it != Filter.NEWS || press }.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
        }
        if (filter == Filter.NEWS) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                if (bulletins.isEmpty()) item {
                    Text("The presses are quiet: no news yet this season.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(bulletins, key = { it.periodKey }) { b ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { open = b }) {
                        Column(Modifier.padding(12.dp)) {
                            Text("${b.masthead} · ${b.dateLine}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(b.headline, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
                            b.items.take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)) }
                            Text("Read full article", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (shown.isEmpty()) item {
                Text("Nothing here yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(shown, key = { it.id }) { e ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(TimeScale.formatWorld(e.worldTimeMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Phase 8B: ideas from the island's AI imagination carry a small badge.
                    val ai = e.message.contains(com.deanxworld.domain.engine.FreeWillPlanner.AI_TAG)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        if (ai) AiBadge()
                        Text(if (ai) e.message.replace(com.deanxworld.domain.engine.FreeWillPlanner.AI_TAG, "") else e.message, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Phase 7: one issue, with its full article on tap (Gemini, cached; or the honest offline edition), Copy and PDF. */
@Composable
private fun BulletinSheet(b: CultureView.Bulletin, expand: suspend (CultureView.Bulletin) -> BulletinUseCase.Article?, onClose: () -> Unit) {
    var article by remember(b.periodKey) { mutableStateOf<BulletinUseCase.Article?>(null) }
    var busy by remember(b.periodKey) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val actions = rememberDeliverableActions()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).heightIn(max = 680.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
                Text(b.masthead, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(b.headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(b.dateLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                b.items.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
                val a = article
                if (a == null) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { busy = true; scope.launch { article = expand(b); busy = false } },
                        modifier = Modifier.padding(top = 14.dp),
                    ) { Text(if (busy) "Setting the type…" else "Read full article (Gemini)") }
                } else {
                    Text(
                        if (a.source == FrontierPaperUseCase.GEMINI) "Full article" + (if (a.cached) " · saved" else "") else "Offline edition",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                    )
                    DeliverableButtons(actions, a.markdown, MarkdownPdf.Doc(a.title, a.markdown, "Dean x World · ${b.masthead}"))
                    MarkdownText(a.markdown, Modifier.padding(top = 6.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onClose) { Text("Close") } }
            }
        }
    }
}

/** Phase 8B: marks an idea that came from the island's AI imagination. */
@Composable
fun AiBadge() {
    Text(
        "AI", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.padding(end = 6.dp)
            .background(MaterialTheme.colorScheme.tertiaryContainer, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
