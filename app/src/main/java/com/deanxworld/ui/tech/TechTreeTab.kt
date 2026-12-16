package com.deanxworld.ui.tech

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.FrontierDiscipline
import com.deanxworld.domain.model.FrontierRecord
import com.deanxworld.domain.model.FrontierStatus
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.TechNode
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.usecase.FrontierPaperUseCase
import com.deanxworld.ui.common.Dot
import com.deanxworld.ui.common.SectionTitle
import com.deanxworld.ui.common.Tag
import com.deanxworld.ui.export.DeliverableButtons
import com.deanxworld.ui.export.MarkdownPdf
import com.deanxworld.ui.export.MarkdownText
import com.deanxworld.ui.export.rememberDeliverableActions
import kotlinx.coroutines.launch

private fun statusColor(s: TechStatus) = when (s) {
    TechStatus.UNLOCKED -> Color(0xFF30A46C)
    TechStatus.RESEARCHING -> Color(0xFF0090FF)
    TechStatus.AVAILABLE -> Color(0xFFE5A000)
    TechStatus.LOCKED -> Color(0xFF8B8D98)
}

/** Phase 6B: what the Tech tab needs from Room for the Research Frontier; loaded a page at a time. */
class FrontierUi(
    val page: suspend (FrontierDiscipline, Int, Int) -> List<FrontierRecord> = { _, _, _ -> emptyList() },
    val expand: suspend (String) -> FrontierPaperUseCase.Paper? = { null },
)

private data class Branch(val title: String, val nodes: List<TechNode.Core>)

/** Fog of Discovery: known, active and one-step-ready nodes show; deeper branches stay hidden. */
fun fogVisible(n: TechNode.Core, status: (String) -> TechStatus): Boolean =
    status(n.id) != TechStatus.LOCKED || n.prerequisites.all { status(it) != TechStatus.LOCKED }

@Composable
fun TechTreeTab(s: WorldSnapshot, frontier: FrontierUi = FrontierUi()) {
    val state = remember(s) { s.techStates.associateBy { it.techId } }
    val progress = remember(s) {
        s.projects.filter { it.status == ProjectStatus.ACTIVE && it.techId != null }
            .associate { it.techId!! to (if (it.workRequired > 0) (it.workDone * 100 / it.workRequired).toInt() else 0) }
    }
    val status: (String) -> TechStatus = { id -> state[id]?.status ?: TechStatus.LOCKED }
    val branches = remember {
        val sixB = TechCatalog.medicineIds + TechCatalog.utilityIds + TechCatalog.transportIds + TechCatalog.cultureIds
        TechCatalog.nodes.filter { it.id !in sixB }.groupBy { it.era }.map { (era, l) -> Branch("Era $era · ${TechCatalog.eraName(era)}", l) } +
            Branch("Medicine & Life Sciences", TechCatalog.nodes.filter { it.id in TechCatalog.medicineIds }) +
            Branch("Utilities & Infrastructure", TechCatalog.nodes.filter { it.id in TechCatalog.utilityIds }) +
            Branch("Transport & Travel", TechCatalog.nodes.filter { it.id in TechCatalog.transportIds }) +
            Branch("Culture & Weather", TechCatalog.nodes.filter { it.id in TechCatalog.cultureIds })
    }
    val unlocked = TechCatalog.nodes.count { status(it.id) == TechStatus.UNLOCKED }
    val hidden = TechCatalog.nodes.count { !fogVisible(it, status) }
    var open by remember { mutableStateOf<FrontierRecord?>(null) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            SectionTitle("Progress")
            Text("$unlocked discoveries", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            if (hidden > 0) Text(
                "$hidden more still lie in the Fog of Discovery; each appears once the knowledge before it is within reach.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (s.frontier.total > 0) Text(
                "${s.frontier.total} frontier breakthrough${if (s.frontier.total == 1) "" else "s"}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
            )
        }
        for (b in branches) {
            val shown = b.nodes.filter { fogVisible(it, status) }
            if (shown.isEmpty()) continue
            val fog = b.nodes.size - shown.size
            item(key = "h:${b.title}") { SectionTitle(b.title) }
            items(shown, key = { it.id }) { node ->
                CoreRow(node, status(node.id), progress[node.id], state[node.id]?.unlockedAtWorldMs, node.id in s.focusTechIds)
            }
            if (fog > 0) item(key = "f:${b.title}") {
                Text(
                    "+ $fog in the fog", Modifier.padding(start = 20.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        frontierSection(s, frontier) { open = it }
        item { Text("", Modifier.padding(12.dp)) }
    }
    open?.let { r -> FrontierSheet(r, frontier) { open = null } }
}

@Composable
private fun CoreRow(node: TechNode.Core, status: TechStatus, pct: Int?, unlockedAt: Long?, decree: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(statusColor(status), 10)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(node.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (node.isPrototype) Tag("Prototype", MaterialTheme.colorScheme.tertiary)
                if (decree) Tag("Decree", Color(0xFFE5A000))
            }
            val parts = buildList {
                if (node.prerequisites.isNotEmpty()) add("needs " + node.prerequisites.joinToString { TechCatalog.byId[it]?.name ?: it })
                node.specialistRoleId?.let { add("specialist: ${SynthesisCatalog.name(it)}") }
                unlockedAt?.let { add(TimeScale.formatWorld(it)) }
            }
            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            if (status == TechStatus.RESEARCHING) "${pct ?: 0}%" else status.name.lowercase(),
            style = MaterialTheme.typography.labelMedium, color = statusColor(status),
        )
    }
}

private const val PAGE = 20

/** Collapsible groups, one per discipline; breakthroughs load from Room a page at a time when opened. */
private fun LazyListScope.frontierSection(s: WorldSnapshot, ui: FrontierUi, onOpen: (FrontierRecord) -> Unit) {
    val counts = HashMap<FrontierDiscipline, Int>()
    for ((pairId, n) in s.frontier.pairCounts) {
        val p = FrontierCatalog.pairs.firstOrNull { it.id == pairId } ?: continue
        counts.merge(p.a, n, Int::plus); counts.merge(p.b, n, Int::plus)
    }
    val openNodes = s.frontier.open.mapNotNull { r -> FrontierCatalog.node(r.id)?.let { r to it } }
    val disciplines = FrontierDiscipline.entries.filter { d ->
        (counts[d] ?: 0) > 0 || openNodes.any { it.second.disciplineA == d || it.second.disciplineB == d }
    }
    if (disciplines.isEmpty()) return
    item(key = "frontier") {
        SectionTitle("Research Frontier")
        Text(
            "Where mature branches meet, the people push past the known tree. Tap a breakthrough for its abstract.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    items(disciplines, key = { "fd:${it.name}" }) { d ->
        FrontierGroup(d, counts[d] ?: 0, openNodes.filter { it.second.disciplineA == d || it.second.disciplineB == d }, ui, onOpen)
    }
}

@Composable
private fun FrontierGroup(
    d: FrontierDiscipline, done: Int, active: List<Pair<FrontierRecord, TechNode.Frontier>>,
    ui: FrontierUi, onOpen: (FrontierRecord) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val rows = remember { mutableStateListOf<FrontierRecord>() }
    var loading by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    fun load() {
        if (loading) return
        loading = true
        scope.launch {
            val next = ui.page(d, PAGE, rows.size)
            rows.addAll(next.filter { n -> rows.none { it.id == n.id } })
            more = next.size == PAGE
            loading = false
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable {
                expanded = !expanded
                if (expanded) { rows.clear(); more = true; load() }
            }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (expanded) "▾" else "▸", Modifier.padding(end = 8.dp), color = MaterialTheme.colorScheme.primary)
            Text(d.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (active.isNotEmpty()) Tag("${active.size} open", Color(0xFF0090FF))
            Text("  $done", style = MaterialTheme.typography.labelMedium, color = Color(0xFF30A46C))
        }
        if (!expanded) return@Column
        for ((r, n) in active) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(if (r.status == FrontierStatus.RESEARCHING) Color(0xFF0090FF) else Color(0xFFE5A000), 8)
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(n.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${n.disciplineA.label} × ${n.disciplineB.label} · working hypothesis",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(r.status.name.lowercase(), style = MaterialTheme.typography.labelSmall)
            }
        }
        for (r in rows) {
            val n = FrontierCatalog.node(r.id) ?: continue
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(r) }.padding(start = 22.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Dot(Color(0xFF30A46C), 8)
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(n.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${n.disciplineA.label} × ${n.disciplineB.label}" + (r.unlockedAtWorldMs?.let { " · ${TimeScale.formatWorld(it)}" } ?: "") +
                            (if (r.paper != null) " · full paper" else ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (loading) CircularProgressIndicator(Modifier.padding(start = 22.dp, top = 4.dp).size(18.dp), strokeWidth = 2.dp)
        else if (more && rows.size < done) TextButton(onClick = { load() }, modifier = Modifier.padding(start = 14.dp)) { Text("Show more") }
    }
}

@Composable
private fun FrontierSheet(r: FrontierRecord, ui: FrontierUi, onClose: () -> Unit) {
    val n = FrontierCatalog.node(r.id) ?: return
    var paper by remember(r.id) { mutableStateOf<FrontierPaperUseCase.Paper?>(null) }
    var busy by remember(r.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val actions = rememberDeliverableActions()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).heightIn(max = 680.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
                Text(n.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "${n.disciplineA.label} × ${n.disciplineB.label} · ${FrontierCatalog.stage(n.depth)}" +
                        (r.unlockedAtWorldMs?.let { " · ${TimeScale.formatWorld(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(n.effect.label, Color(0xFF30A46C))
                    if (n.isPrototype) Tag("Prototype", MaterialTheme.colorScheme.tertiary)
                }
                SectionTitle("Abstract")
                Text(r.abstract ?: FrontierCatalog.mechanism(n).finding, style = MaterialTheme.typography.bodyMedium)
                val p = paper
                if (p == null) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { busy = true; scope.launch { paper = ui.expand(r.id); busy = false } },
                        modifier = Modifier.padding(top = 14.dp),
                    ) { Text(if (busy) "Writing the paper…" else if (r.paper != null) "Open full paper" else "Expand full paper (Gemini)") }
                } else {
                    SectionTitle(if (p.source == FrontierPaperUseCase.GEMINI) "Full paper" + (if (p.cached) " · saved" else "") else "Offline write-up")
                    DeliverableButtons(actions, p.markdown, MarkdownPdf.Doc(p.title, p.markdown, "Dean x World · Research Frontier"))
                    MarkdownText(p.markdown, Modifier.padding(top = 6.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onClose) { Text("Close") } }
            }
        }
    }
}
