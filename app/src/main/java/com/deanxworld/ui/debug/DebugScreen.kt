package com.deanxworld.ui.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TrialOverride

private const val HOUR_MS = 3_600_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugScreen(
    state: DebugUiState,
    onAdvanceDays: (Long) -> Unit,
    onPretendAway: (Long) -> Unit,
    onReset: () -> Unit,
    onSetCap: (Int) -> Unit,
    onRaiseNeed: (String) -> Unit,
    onNextTrial: (TrialOverride?) -> Unit,
    modifier: Modifier = Modifier,
    /** Phase 4: the Prophet / Gemini settings card, shown first. */
    header: @Composable () -> Unit = {},
) {
    var filter by rememberSaveable { mutableStateOf(EventFilter.ALL) }
    val shownEvents = state.events.filter { filter.matches(it.type) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Simulation debug", style = MaterialTheme.typography.titleLarge)
            if (state.loading) Text("Catching up…", style = MaterialTheme.typography.bodySmall)
        }
        item { header() }
        item {
            Section("World") {
                Line("Clock", state.worldClock)
                Line("World day", state.worldDay.toString())
                Line("Era", state.era)
                Line("Tech", "${state.techUnlocked} / ${state.techTotal} unlocked")
                Line("Population", "${state.population}  (avg level ${"%.1f".format(state.averageLevel)})")
                state.populationByRole.forEach { (role, n) -> Line("  $role", n.toString()) }
                Line("On archive", state.archiveCount.toString())
            }
        }
        item {
            Section("Last catch-up") { Text(state.lastCatchUp, fontFamily = FontFamily.Monospace) }
        }
        item {
            Section("Controls") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !state.busy, onClick = { onAdvanceDays(1) }) { Text("+1 day") }
                    OutlinedButton(enabled = !state.busy, onClick = { onAdvanceDays(30) }) { Text("+30 days") }
                    OutlinedButton(enabled = !state.busy, onClick = { onAdvanceDays(TimeScale.DAYS_PER_YEAR) }) { Text("+1 year") }
                }
                Text("Pretend I was away", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !state.busy, onClick = { onPretendAway(HOUR_MS) }) { Text("1 h") }
                    OutlinedButton(enabled = !state.busy, onClick = { onPretendAway(24 * HOUR_MS) }) { Text("24 h") }
                    OutlinedButton(enabled = !state.busy, onClick = { onPretendAway(7 * 24 * HOUR_MS) }) { Text("7 days") }
                }
                Text("Population cap", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(250, 1_000, 2_000).forEach { cap ->
                        FilterChip(
                            selected = state.populationCap == cap,
                            enabled = !state.busy,
                            onClick = { onSetCap(cap) },
                            label = { Text("%,d".format(cap)) },
                        )
                    }
                }
                Text("Raise need", style = MaterialTheme.typography.labelMedium)
                RaiseNeedMenu(state.matrixRoles, enabled = !state.busy, onRaiseNeed = onRaiseNeed)
                Text("Next prototype trial", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.nextTrial == null, onClick = { onNextTrial(null) }, label = { Text("Natural") })
                    FilterChip(
                        selected = state.nextTrial == TrialOverride.FORCE_SUCCESS,
                        onClick = { onNextTrial(TrialOverride.FORCE_SUCCESS) },
                        label = { Text("Force success") },
                    )
                    FilterChip(
                        selected = state.nextTrial == TrialOverride.FORCE_FAIL,
                        onClick = { onNextTrial(TrialOverride.FORCE_FAIL) },
                        label = { Text("Force fail") },
                    )
                }
                // Wiping the world takes a confirmation: one stray tap must never erase centuries of history.
                var confirmReset by remember { mutableStateOf(false) }
                TextButton(enabled = !state.busy, onClick = { confirmReset = true }) { Text("Reset world…") }
                if (confirmReset) ResetWorldDialog(onConfirm = { confirmReset = false; onReset() }, onDismiss = { confirmReset = false })
            }
        }
        item { PopulationCard(state) }
        item { PrototypesCard(state) }
        item { StylesCard(state) }
        item {
            Section("Active research (${state.projects.size})") {
                if (state.projects.isEmpty()) Text("None", style = MaterialTheme.typography.bodySmall)
                state.projects.forEach { p ->
                    Text("${p.title} · ${p.discipline} · ${p.assignees} assigned", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { p.progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
        item {
            Text("Recent events", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EventFilter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                }
            }
        }
        items(shownEvents, key = { it.id }) { e ->
            Column {
                Text(
                    "${TimeScale.formatWorld(e.worldTimeMs)} · ${e.type.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(e.message, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.padding(top = 4.dp))
            }
        }
    }
}

private enum class EventFilter(val label: String, val types: Set<SimEventType>?) {
    ALL("All", null),
    SEEDING("Seeding", setOf(SimEventType.NEED_RAISED, SimEventType.SPECIALIST_SEEDED, SimEventType.CITIZEN_UPSKILLED)),
    TRIALS("Trials", setOf(SimEventType.PROTOTYPE_SUCCEEDED, SimEventType.PROTOTYPE_FAILED));

    fun matches(t: SimEventType) = types == null || t in types
}

@Composable
private fun RaiseNeedMenu(roles: List<Pair<String, String>>, enabled: Boolean, onRaiseNeed: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(enabled = enabled, onClick = { open = true }) { Text("Pick a matrix role…") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            roles.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onRaiseNeed(id) })
            }
        }
    }
}

@Composable
private fun PopulationCard(state: DebugUiState) {
    Section("Population") {
        Line("Citizens", "${state.population} / ${"%,d".format(state.populationCap)}")
        val cap = state.populationCap.coerceAtLeast(1)
        Box(Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { (state.population.toFloat() / cap).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
            )
            // 90% line: seeding stops here and upskilling takes over.
            Box(
                Modifier.fillMaxWidth(state.seedingThreshold.toFloat() / cap).height(8.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(Modifier.width(2.dp).height(8.dp).background(MaterialTheme.colorScheme.error))
            }
        }
        Line("Seeding stops at", "%,d (90%%)".format(state.seedingThreshold))
        Line("Born through synthesis", state.seededCount.toString())
        Spacer(Modifier.height(4.dp))
        Text("Roles by tier", style = MaterialTheme.typography.labelMedium)
        state.roleRows.forEach { Line("T${it.tier}  ${it.name}", it.count.toString()) }
        Spacer(Modifier.height(4.dp))
        Text("Needs (${state.needs.count { it.status == "PENDING" }} pending)", style = MaterialTheme.typography.labelMedium)
        if (state.needs.isEmpty()) Text("None yet", style = MaterialTheme.typography.bodySmall)
        state.needs.forEach { n ->
            Line(n.role, n.status)
            Text(
                listOf(n.reason, n.note).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PrototypesCard(state: DebugUiState) {
    Section("Prototypes (${state.prototypes.size} active)") {
        if (state.prototypes.isEmpty()) Text("None in progress", style = MaterialTheme.typography.bodySmall)
        state.prototypes.forEach { p ->
            val b = p.breakdown
            Text("${p.title} · attempt ${p.attempt}", style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { p.progress }, modifier = Modifier.fillMaxWidth())
            Line("Success chance", pct(b.chanceBp))
            Text(
                "base ${pct(b.baseBp)} · era ${signed(b.eraBp)} · skill ${signed(b.skillBp)} (avg L${b.avgDisciplineLevel})\n" +
                    "specialist ${signed(b.specialistBp)} · style ${signed(b.styleBp)} · cross ${signed(b.crossBp)} · retry ${signed(b.retryBp)}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            p.lastRootCause?.let { Text("Last failure: $it", style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(6.dp))
        }
        Text("Last 5 trials", style = MaterialTheme.typography.labelMedium)
        if (state.recentTrials.isEmpty()) Text("No rolls yet", style = MaterialTheme.typography.bodySmall)
        state.recentTrials.forEach { t ->
            Line(t.label, if (t.succeeded) "OK" else "FAIL")
            Text(t.detail, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun StylesCard(state: DebugUiState) {
    Section("Styles") {
        state.styleQuadrants.forEach { (label, n) -> Line(label, n.toString()) }
        Spacer(Modifier.height(4.dp))
        Text("Active teams", style = MaterialTheme.typography.labelMedium)
        if (state.teamStyles.isEmpty()) Text("None", style = MaterialTheme.typography.bodySmall)
        state.teamStyles.forEach { t ->
            val m = t.mix
            Text(t.title, style = MaterialTheme.typography.bodyMedium)
            Text(
                "T${m.theoretical}/E${m.experimental} · Mi${m.minimalist}/Mo${m.monumental} · rate ${signedPct(t.ratePct)}" +
                    (if (m.crossMethod) " · cross-method" else "") + (if (m.crossScale) " · cross-scale" else ""),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

private fun pct(bp: Int) = "%d.%02d%%".format(bp / 100, kotlin.math.abs(bp % 100))
private fun signed(bp: Int) = (if (bp >= 0) "+" else "-") + pct(kotlin.math.abs(bp))
private fun signedPct(p: Int) = (if (p >= 0) "+" else "") + "$p%"

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
    }
}

/** Asks twice before a reset: the Year and population are named, and the safe choice is the default. */
@Composable
internal fun ResetWorldDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Erase this whole world?") },
        text = {
            androidx.compose.foundation.layout.Column {
                Text("Every citizen, elder, creation, chat and artifact will be deleted and a new island begins at Year 0. This cannot be undone.")
                Text("Type RESET to confirm.", modifier = Modifier.padding(top = 8.dp))
                androidx.compose.material3.OutlinedTextField(value = typed, onValueChange = { typed = it.take(10) }, singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = typed.trim() == "RESET", onClick = onConfirm) { Text("Erase world") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep my world") } },
    )
}
