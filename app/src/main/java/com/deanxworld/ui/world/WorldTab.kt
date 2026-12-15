package com.deanxworld.ui.world

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.ui.common.Dot
import com.deanxworld.ui.common.RoleColors
import com.deanxworld.ui.world.island.Activity
import com.deanxworld.ui.world.island.Bake
import com.deanxworld.ui.world.island.Crowd
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.Town
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorldTab(
    snapshot: WorldSnapshot,
    commands: List<ProphetCommand> = emptyList(),
    events: List<SimEvent> = emptyList(),
    onOpenWork: (Long) -> Unit = {},
    landmarkNames: Map<Long, String> = emptyMap(),
) {
    val seed = snapshot.world.rngSeed
    // Island once per world; town only when its coarse inputs change; walkers whenever the world ticks.
    val map by produceState<com.deanxworld.ui.world.island.IslandMap?>(null, seed) {
        value = withContext(Dispatchers.Default) { IslandGenerator.generate(seed) }
    }
    val inputs = remember(snapshot, landmarkNames) { TownInputs.of(snapshot, landmarkNames) }
    val built by produceState<Triple<Town, com.deanxworld.ui.world.island.Baked, androidx.compose.ui.graphics.ImageBitmap>?>(null, map, inputs) {
        val m = map ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val town = TownPlanner(m, inputs).plan()
            val baked = Bake.of(town)
            Triple(town, baked, Bitmap.createBitmap(baked.px, baked.w, baked.h, Bitmap.Config.ARGB_8888).asImageBitmap())
        }
    }
    val scene by produceState<IslandScene?>(null, built, snapshot) {
        val b = built ?: return@produceState
        value = withContext(Dispatchers.Default) {
            IslandScene(b.first, b.second, b.third, Crowd.of(snapshot, b.first), inputs.scale == ScaleStyle.MONUMENTAL)
        }
    }
    val progress = remember(snapshot) {
        snapshot.projects.associate { it.id to if (it.workRequired > 0 && it.workRequired != Long.MAX_VALUE) (it.workDone.toFloat() / it.workRequired).coerceIn(0f, 1f) else 0f }
    }
    val recentFailure = remember(events, snapshot.world.worldTimeMs) {
        events.any { it.type == SimEventType.PROTOTYPE_FAILED && it.worldTimeMs >= snapshot.world.worldTimeMs - 60 * TimeScale.DAY_MS }
    }
    var picked by remember { mutableStateOf<Picked?>(null) }
    var showLegend by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        val sc = scene
        if (sc == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("Shaping the island…", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            }
        } else {
            IslandCanvas(sc, { progress[it] ?: 0f }, recentFailure, picked, { picked = it })
        }

        val p = picked
        if (p != null && sc != null) {
            InspectCard(p, snapshot, sc, progress, commands, onOpenWork, { picked = null }, Modifier.align(Alignment.BottomCenter).padding(10.dp))
        } else {
            Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                if (showLegend) {
                    FlowRow(
                        Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RoleColors.seedLegend.forEach { (name, color) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Dot(color, 8)
                                Text(name, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text("· specialists in other colors", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    if (showLegend) "Hide colors" else "Pinch to zoom · tap anyone or anything · colors",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                        .clickable { showLegend = !showLegend }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun InspectCard(
    picked: Picked,
    snapshot: WorldSnapshot,
    scene: IslandScene,
    progress: Map<Long, Float>,
    commands: List<ProphetCommand>,
    onOpenWork: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
        elevation = CardDefaults.cardElevation(6.dp),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 6.dp)) {
            when (picked) {
                is Picked.Citizen -> {
                    val w = picked.walker
                    val c = snapshot.citizens.firstOrNull { it.id == w.citizenId }
                    val role = snapshot.roles.firstOrNull { it.id == w.roleId }?.name ?: w.roleId
                    val project = w.projectId?.let { id -> snapshot.projects.firstOrNull { it.id == id } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(RoleColors.of(w.roleId), 10)
                        Text(" ${c?.name ?: "Citizen"}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClose) { Text("Close") }
                    }
                    Text("$role · Level ${c?.skillLevel ?: "?"}", style = MaterialTheme.typography.bodyMedium)
                    if (c != null) {
                        Text(
                            "Style: ${c.methodStyle.name.lowercase().replaceFirstChar { it.uppercase() }} · ${c.scaleStyle.name.lowercase().replaceFirstChar { it.uppercase() }}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val doing = when (w.activity) {
                        Activity.BUILD -> "Building"
                        Activity.CARRY -> "Hauling materials for"
                        Activity.THINK -> "Thinking through"
                        Activity.STORY -> "Writing for"
                        Activity.CODE -> "Writing code for"
                        Activity.GEAR -> "Engineering"
                        Activity.READ -> "Studying in"
                        Activity.TEND -> "Tending the parks and monuments"
                        Activity.IDLE -> "Resting near the Sanctuary"
                    }
                    val task = when {
                        project == null -> doing
                        project.workRequired == Long.MAX_VALUE -> "$doing ${project.title}"
                        else -> "$doing ${project.title} · ${((progress[project.id] ?: 0f) * 100).toInt()}%"
                    }
                    Text("Now: $task", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
                }
                is Picked.Thing -> {
                    val s = picked.structure
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClose) { Text("Close") }
                    }
                    val detail = when {
                        s.scaffold && s.projectId != null -> "${s.detail} · ${((progress[s.projectId] ?: 0f) * 100).toInt()}% built"
                        s.district != null -> {
                            val here = scene.walkers.count { w -> w.projectId != null && snapshot.projects.firstOrNull { it.id == w.projectId }?.let { p ->
                                com.deanxworld.ui.world.WorldLayout.zoneFor(p.kind, p.requiredRoleId).name == s.district.name
                            } == true }
                            "${s.detail}" + if (here > 0) " · $here at work here" else ""
                        }
                        else -> s.detail
                    }
                    if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (s.kind == Kind.LANDMARK || s.kind == Kind.SITE) {
                        val cmd = commands.firstOrNull { it.projectId == s.projectId }
                        if (cmd != null) {
                            Text("Decree: \"${cmd.text}\"", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                            if (cmd.status == CommandStatus.COMPLETED && cmd.artifact != null) {
                                TextButton(onClick = { onOpenWork(cmd.id) }) { Text("Read its dedication") }
                            }
                        }
                    } else {
                        Text("", Modifier.padding(bottom = 4.dp))
                    }
                }
            }
        }
    }
}

/** Specialist names for the legend-free inspect card (kept for callers that only have a role id). */
fun roleName(id: String): String = SynthesisCatalog.byId[id]?.name ?: id.lowercase().replaceFirstChar { it.uppercase() }
