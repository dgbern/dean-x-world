package com.deanxworld.ui.civic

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.ui.common.Dot
import com.deanxworld.ui.common.RoleColors
import com.deanxworld.ui.common.SectionTitle
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private data class RoleRow(
    val id: String, val name: String, val tier: Int, val lineage: String?, val count: Int,
    val avgLevel: Int, val maxLevel: Int, val theoreticalPct: Int, val monumentalPct: Int, val busy: Int,
)

/** Roles and their lineage: who exists, where each specialist came from, and how they lean. */
@Composable
fun CivicTab(
    s: WorldSnapshot,
    loadElders: suspend (Int, Int) -> List<com.deanxworld.domain.model.Elder> = { _, _ -> emptyList() },
    countElders: suspend () -> Int = { 0 },
) {
    // Phase 6A: the Hall of Elders, paged from Room. It reloads when someone new retires.
    val newestId = s.citizens.maxOfOrNull { it.id } ?: 0L
    val elders = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf<com.deanxworld.domain.model.Elder>() }
    var elderTotal by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var loadingMore by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(newestId) {
        elderTotal = countElders()
        val first = loadElders(ELDER_PAGE, 0)
        elders.clear(); elders.addAll(first)
    }
    val rows = remember(s) {
        val busy = s.assignments.map { it.citizenId }.toSet()
        val names = s.roles.associate { it.id to it.name }
        val byRole = s.citizens.groupBy { it.roleId }
        s.roles.sortedWith(compareBy({ it.tier }, { it.createdAtWorldMs }, { it.name })).map { r ->
            val cs = byRole[r.id].orEmpty()
            RoleRow(
                r.id, r.name, r.tier,
                if (r.parentRoleAId != null) "${names[r.parentRoleAId] ?: r.parentRoleAId} + ${names[r.parentRoleBId] ?: r.parentRoleBId}" else null,
                cs.size,
                if (cs.isEmpty()) 0 else cs.sumOf { it.skillLevel } / cs.size,
                cs.maxOfOrNull { it.skillLevel } ?: 0,
                if (cs.isEmpty()) 0 else cs.count { it.methodStyle == MethodStyle.THEORETICAL } * 100 / cs.size,
                if (cs.isEmpty()) 0 else cs.count { it.scaleStyle == ScaleStyle.MONUMENTAL } * 100 / cs.size,
                cs.count { it.id in busy },
            )
        }
    }
    val cap = s.world.populationCap
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            SectionTitle("Population")
            Text("${s.citizens.size} of $cap", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            LinearProgressIndicator(
                progress = { s.citizens.size.toFloat() / cap.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            )
            val pending = s.needs.count { it.status.name == "PENDING" }
            if (pending > 0) Text("$pending specialist need(s) waiting for seeding", style = MaterialTheme.typography.bodySmall)
        }
        item { GovernmentSection(s) }
        item { TelemetryCard(s) }
        item {
            SectionTitle("Hall of Elders · $elderTotal")
            if (elderTotal == 0) {
                val oldest = s.citizens.maxOfOrNull { com.deanxworld.domain.engine.CivicPlanner.ageYears(it, s.world.worldTimeMs) } ?: 0
                Text(
                    "No one has retired yet. Veterans retire between 65 and 84 and hand their craft to an apprentice; the eldest citizen is $oldest.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(elders, key = { "e${it.id}" }) { ElderItem(it) }
        if (elders.size < elderTotal) item {
            androidx.compose.material3.TextButton(
                enabled = !loadingMore,
                onClick = {
                    loadingMore = true
                    scope.launch {
                        elders.addAll(loadElders(ELDER_PAGE, elders.size).filter { e -> elders.none { it.id == e.id } })
                        loadingMore = false
                    }
                },
            ) { Text("Show ${minOf(ELDER_PAGE, elderTotal - elders.size)} more elders") }
        }
        rows.groupBy { it.tier }.forEach { (tier, list) ->
            item { SectionTitle(if (tier == 0) "Founding roles" else "Tier $tier specialists") }
            items(list, key = { it.id }) { RoleItem(it) }
        }
        item { Text("", Modifier.padding(12.dp)) }
    }
}

@Composable
private fun RoleItem(r: RoleRow) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(RoleColors.of(r.id), 12)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(r.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            val sub = buildList {
                r.lineage?.let { add("from $it") }
                if (r.count > 0) {
                    add("avg lvl ${r.avgLevel}, max ${r.maxLevel}")
                    add("${r.theoreticalPct}% theoretical, ${r.monumentalPct}% monumental")
                } else add("not yet seeded")
            }
            Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
            Text(r.count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (r.count > 0) Text("${r.busy} at work", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val ELDER_PAGE = 20

/** Phase 6A: the government of the day, its policies, and the towns. */
@Composable
private fun GovernmentSection(s: WorldSnapshot) {
    val civic = s.civic
    val g = civic.government
    SectionTitle("Government")
    if (g == null) {
        Text(
            "No government yet. Once the people number ${com.deanxworld.domain.engine.CivicPlanner.GOVERNMENT_POPULATION} and found a second town, " +
                "they will choose one; its form follows who leads them.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(g.form.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        com.deanxworld.domain.usecase.CivicView.leader(s)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        val seat = if (civic.established(com.deanxworld.domain.model.CivicKey.CAPITOL)) "Seat: ${g.form.seat}" else "Seat: ${g.form.seat} (not yet built)"
        val since = "Since ${com.deanxworld.domain.engine.TimeScale.formatWorld(g.formSinceWorldMs)}"
        val election = g.nextElectionWorldMs?.let { " · next election ${com.deanxworld.domain.engine.TimeScale.formatWorld(it)}" }.orEmpty()
        Text("$seat · $since$election", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "The Prophet relays your decrees to the ${g.form.leaderTitle}. " + when (g.form) {
                com.deanxworld.domain.model.GovernmentForm.MONARCHY -> "The Royal Court commands a quarter more hands to each decree."
                com.deanxworld.domain.model.GovernmentForm.TECHNOCRACY -> "The Council plans each decree tightly: 10% less work."
                com.deanxworld.domain.model.GovernmentForm.REPUBLIC -> "The Cabinet shares each decree among ministries: a few more hands, 5% less work."
            },
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
        )
        if (civic.policies.isNotEmpty()) {
            Text("Policies", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            civic.policies.reversed().forEach { p ->
                Text("• ${p.name}: ${p.summary}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val towns = com.deanxworld.domain.usecase.CivicView.towns(s)
    if (towns.isNotEmpty() || civic.works.isNotEmpty()) {
        Text("Towns and civic works", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        towns.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        civic.works.filter { !it.key.isDistrict }.forEach { w ->
            val state = if (w.status == com.deanxworld.domain.model.CivicStatus.ESTABLISHED) "opened" else "building ${com.deanxworld.domain.usecase.CivicView.pct(s, w.projectId)}%"
            Text("• ${w.name} ($state)", style = MaterialTheme.typography.bodySmall)
        }
    }
    Text("Library: ${com.deanxworld.domain.usecase.CivicView.library(s)}", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun ElderItem(e: com.deanxworld.domain.model.Elder) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(RoleColors.of(e.roleId), 10)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(e.fullName + (e.ledAs?.let { " · once $it" } ?: ""), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            val age = ((e.retiredAtWorldMs - e.birthWorldMs) / com.deanxworld.domain.engine.TimeScale.YEAR_MS)
            val line = buildList {
                add("${com.deanxworld.domain.catalog.SynthesisCatalog.name(e.roleId)}, level ${e.level}")
                add("retired ${com.deanxworld.domain.engine.TimeScale.formatWorld(e.retiredAtWorldMs)} at $age")
                e.mentorName?.let { add("trained by $it") }
                e.apprenticeName?.let { add("apprentice: $it") }
            }
            Text(line.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Phase 6B: the island's systems at a glance. A row appears only once the people have discovered
 * that system, so a young world shows nothing here and the card stays out of the way.
 */
@Composable
private fun TelemetryCard(s: WorldSnapshot) {
    val t = remember(s) { com.deanxworld.domain.usecase.SystemsView.telemetry(s) }
    val anything = t.powerKnown || t.waterKnown || t.medicalKnown || t.ai != null || t.archive != null || t.frontierTotal > 0
    if (!anything) return
    Column {
        SectionTitle("Island telemetry")
        androidx.compose.material3.Surface(
            shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (t.powerKnown) Meter(
                    "Power", "${t.supplyMw} MW supply · ${t.demandMw} MW demand",
                    t.demandMw.toFloat() / t.supplyMw.coerceAtLeast(1), t.demandMw > t.supplyMw,
                )
                if (t.waterKnown) Meter(
                    "Water & cooling", "${t.waterLoad} of ${t.waterCapacity} m³/day",
                    t.waterLoad.toFloat() / t.waterCapacity.coerceAtLeast(1), t.waterLoad > t.waterCapacity,
                )
                if (t.computeKnown) Meter("Data Center compute", "${t.computeLoadPct}% load", t.computeLoadPct / 100f, false)
                if (t.throttlePct < 100) Line("Grid strain", "research slowed to ${t.throttlePct}% while engineers expand capacity", warn = true)
                if (t.medicalKnown) Meter(
                    "Medical Index", "${t.medicalIndex}/100" + if (t.longevityYears > 0) " · lifespans +${t.longevityYears} yrs" else "",
                    t.medicalIndex / 100f, false,
                )
                if (t.researchPaceX10 > 10) Line("Research pace", "${t.researchPaceX10 / 10}.${t.researchPaceX10 % 10}× (institutions; never past 3×)")
                Line("Institutional memory", com.deanxworld.domain.usecase.CivicView.library(s))
                t.archive?.let { Line("Cloud Archive", it.substringAfter("(").removeSuffix(")")) }
                t.ai?.let { Line("Island AI", it.substringAfter("(").removeSuffix(")")) }
                if (t.frontierTotal > 0 || t.activeHypothesis != null) Line(
                    "Research Frontier",
                    "${t.frontierTotal} breakthrough${if (t.frontierTotal == 1) "" else "s"}" +
                        (t.activeHypothesis?.let { " · now: $it" } ?: "") +
                        (if (t.focus.isNotEmpty()) " · focus: ${t.focus.joinToString()}" else ""),
                )
                // Phase 7: weather, travel and culture.
                val weather = com.deanxworld.domain.usecase.CultureView.weather(s)
                Line("Weather", weather.label + if (t.weatherMw > 0) " · this month adds ${t.weatherMw} MW (rain for the dam, wind & sun for renewables)" else "")
                val travel = com.deanxworld.domain.usecase.CultureView.transportLines(s)
                if (travel.isNotEmpty()) Line("Transport", travel.joinToString(" · "))
                com.deanxworld.domain.usecase.CultureView.festival(s)?.let { Line("Festival", it) }
                s.expeditions.lastOrNull()?.let { e ->
                    Line("Expedition", if (e.status == com.deanxworld.domain.model.ExpeditionStatus.UNDERWAY) "${e.name} to ${e.destination}, led by ${e.leader}"
                        else "${e.name} home from ${e.destination}: ${e.finding}")
                }
                s.civic.government?.let { g ->
                    Line("Government", g.form.label + " · " + com.deanxworld.domain.engine.Governance.leaderLine(g) +
                        (s.civic.policies.lastOrNull()?.let { " · ${it.name}" } ?: ""))
                }
            }
        }
    }
}

@Composable
private fun Meter(label: String, value: String, fraction: Float, warn: Boolean) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(value, style = MaterialTheme.typography.bodySmall, color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
        )
    }
}

@Composable
private fun Line(label: String, value: String, warn: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(0.42f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(
            value, Modifier.weight(0.58f), style = MaterialTheme.typography.bodySmall,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

