package com.deanxworld.ui.world

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.layout.heightIn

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.ui.common.Dot
import com.deanxworld.ui.common.RoleColors
import com.deanxworld.ui.world.island.Baked
import com.deanxworld.ui.world.island.Bake
import com.deanxworld.ui.world.island.Crowd
import com.deanxworld.ui.world.island.Inspect
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.IslandMap
import com.deanxworld.ui.world.island.LandmarkWork
import com.deanxworld.ui.world.island.RoamContext
import com.deanxworld.ui.world.island.Roamer
import com.deanxworld.ui.world.island.Roaming
import com.deanxworld.ui.world.island.Town
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class Built(val town: Town, val baked: Baked, val terrain: ImageBitmap, val ctx: RoamContext, val layer: StaticLayer)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorldTab(
    snapshot: WorldSnapshot,
    events: List<SimEvent> = emptyList(),
    onOpenWork: (Long) -> Unit = {},
    landmarkWorks: Map<Long, LandmarkWork> = emptyMap(),
    remodels: List<com.deanxworld.domain.model.BuildingRemodel> = emptyList(),
    onOpenArchive: () -> Unit = {},
    onCanopy: (Int) -> Unit = {},
    readNote: (suspend (String) -> com.deanxworld.domain.usecase.CreationNoteUseCase.Note?)? = null,
) {
    val seed = snapshot.world.rngSeed
    var noteRef by remember { mutableStateOf<String?>(null) }
    val onReadNote: ((String) -> Unit)? = readNote?.let { { ref: String -> noteRef = ref } }
    noteRef?.let { ref -> readNote?.let { r -> CreationNoteSheet(ref, r) { noteRef = null } } }
    // Island once per world; town only when its coarse inputs change; plans whenever the world ticks.
    val map by produceState<IslandMap?>(null, seed) {
        value = withContext(Dispatchers.Default) { IslandGenerator.generate(seed) }
    }
    val names = remember(landmarkWorks) { landmarkWorks.mapValues { it.value.title } }
    val inputs = remember(snapshot, names, remodels) { TownInputs.of(snapshot, names, remodels) }
    val built by produceState<Built?>(null, map, inputs) {
        val m = map ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val town = TownPlanner(m, inputs).plan()
            val baked = Bake.of(town)
            Built(town, baked, Bitmap.createBitmap(baked.px, baked.w, baked.h, Bitmap.Config.ARGB_8888).asImageBitmap(), RoamContext(town),
                StaticLayer.of(town, baked.w, baked.h, inputs.scale == ScaleStyle.MONUMENTAL))
        }
    }
    // Phase 8A: tell the people how green the island is, so free will steers toward green renewal near the floor.
    LaunchedEffect(built) { built?.town?.freeWill?.canopyPermille?.let { if (it != snapshot.world.canopyPermille) onCanopy(it) } }
    val roaming = remember { Roaming() }
    val scene by produceState<IslandScene?>(null, built, snapshot) {
        val b = built ?: return@produceState
        val plans = withContext(Dispatchers.Default) { Crowd.plans(snapshot, b.town) }
        roaming.update(b.ctx, plans)
        value = IslandScene(b.town, b.baked, b.terrain, b.ctx, plans, inputs.scale == ScaleStyle.MONUMENTAL, b.layer)
    }
    val progress = remember(snapshot) {
        snapshot.projects.associate { it.id to if (it.workRequired > 0 && it.workRequired != Long.MAX_VALUE) (it.workDone.toFloat() / it.workRequired).coerceIn(0f, 1f) else 0f }
    }
    val recentFailure = remember(events, snapshot.world.worldTimeMs) {
        events.any { it.type == SimEventType.PROTOTYPE_FAILED && it.worldTimeMs >= snapshot.world.worldTimeMs - 60 * TimeScale.DAY_MS }
    }
    // Phase 7: what moves and what the sky does; all UI-side, from the snapshot.
    val culture = remember(snapshot) { com.deanxworld.domain.usecase.CultureView.scene(snapshot) }
    val traffic = remember(scene?.town, culture.motorcars) { scene?.town?.let { com.deanxworld.ui.world.island.Traffic(it, culture) } }
    val day = TimeScale.worldDay(snapshot.world.worldTimeMs)
    val fx = remember(day, culture.festival, culture.flora, culture.fireworks) {
        com.deanxworld.ui.world.island.LiveFx(
            com.deanxworld.domain.engine.Weather.kind(seed, day), com.deanxworld.domain.engine.Weather.rainedRecently(seed, day),
            culture.festival, culture.fireworks, culture.flora,
        )
    }
    LaunchedEffect(scene?.ctx, fx) { scene?.ctx?.let { it.festival = fx.festival; it.afterRain = fx.rainedRecently } }
    var picked by remember { mutableStateOf<Picked?>(null) }
    var followId by remember { mutableStateOf<Long?>(null) }
    var showLegend by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        val sc = scene
        if (sc == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("Shaping the island…", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            }
        } else {
            IslandCanvas(
                sc, roaming, snapshot.world.worldTimeMs, snapshot.world.timeScale,
                { progress[it] ?: 0f }, recentFailure, picked, followId,
                onPick = { p ->
                    picked = p
                    if (p !is Picked.Citizen || p.citizenId != followId) followId = null
                },
                onUserMove = { followId = null },
                traffic = traffic, fx = fx,
            )
        }

        // Phase 5.1: the island's beauty, and any Beautify decree under way.
        sc?.town?.inputs?.let { inp ->
            val label = inp.beautifyProjectId?.let { "Beautify decree under way · ${((progress[it] ?: 0f) * 100).toInt()}%" }
                ?: if (inp.beautyTier > 0) "Island beauty · tier ${inp.beautyTier} of ${TownInputs.MAX_BEAUTY}" else null
            if (label != null) {
                Text(
                    label, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        val p = picked
        if (p != null && sc != null) {
            val mod = Modifier.align(Alignment.BottomCenter).padding(10.dp)
            when (p) {
                is Picked.Citizen -> CitizenCard(
                    p.citizenId, snapshot, roaming, progress, following = followId == p.citizenId,
                    onFollow = { followId = if (followId == p.citizenId) null else p.citizenId },
                    onClose = { picked = null; followId = null }, modifier = mod,
                )
                is Picked.Thing -> {
                    val card = remember(p, snapshot, sc, landmarkWorks) {
                        Inspect.card(p.structure, sc.town, snapshot, sc.plans, landmarkWorks) { progress[it] ?: 0f }
                    }
                    ThingCardView(card, onOpenWork, onOpenArchive, { picked = null }, mod, onReadNote)
                }
                is Picked.Vehicle -> VehicleCard(p.mover, { picked = null }, mod)
            }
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

/** Phase 7: what a tapped vehicle, ship or aircraft is, where it runs, and which discovery made it. */
@Composable
private fun VehicleCard(m: com.deanxworld.ui.world.island.Traffic.Mover, onClose: () -> Unit, modifier: Modifier) {
    InspectorShell(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.type.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        Text("Route: ${m.route}", style = MaterialTheme.typography.bodySmall)
        val tech = com.deanxworld.domain.catalog.TechCatalog.byId[m.type.tech]
        Text("From ${tech?.name ?: m.type.tech}" + (tech?.let { " (Era ${it.era})" } ?: ""), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InspectorShell(modifier: Modifier, content: @Composable () -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
        elevation = CardDefaults.cardElevation(6.dp),
    ) { Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 10.dp)) { content() } }
}

@Composable
private fun CitizenCard(
    citizenId: Long,
    snapshot: WorldSnapshot,
    roaming: Roaming,
    progress: Map<Long, Float>,
    following: Boolean,
    onFollow: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    // The roamer changes every frame; refresh the card twice a second.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(citizenId) { while (true) { delay(500); tick++ } }
    val c = snapshot.citizens.firstOrNull { it.id == citizenId }
    val r: Roamer? = roaming.roamers[citizenId]
    val roleId = r?.roleId ?: c?.roleId ?: ""
    val role = snapshot.roles.firstOrNull { it.id == roleId }?.name ?: SynthesisCatalog.name(roleId)
    val project = r?.projectId?.let { id -> snapshot.projects.firstOrNull { it.id == id } }
    InspectorShell(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(RoleColors.of(roleId), 10)
            Text(" ${c?.fullName ?: "Citizen"}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        val age = c?.let { com.deanxworld.domain.engine.CivicPlanner.ageYears(it, snapshot.world.worldTimeMs) }
        Text("$role · Level ${c?.skillLevel ?: "?"}" + (age?.let { " · age $it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
        c?.mentorName?.let { m ->
            Text(
                "Apprenticed to $m" + if (c.catchUpLevel > c.skillLevel) " · catching up to level ${c.catchUpLevel}" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (c != null && c.mentorName == null && c.parentCitizenAId != null) {
            val a = snapshot.citizens.firstOrNull { it.id == c.parentCitizenAId }?.fullName
            val b = snapshot.citizens.firstOrNull { it.id == c.parentCitizenBId }?.fullName
            if (a != null || b != null) Text("Trained by ${listOfNotNull(a, b).joinToString(" and ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Phase 8A: specialty titles the people invented, passed down through mentorship; and guilds.
        if (c != null) {
            val culture = snapshot.creations.culture.filter { it.status == com.deanxworld.domain.model.CreationStatus.STANDING }
            culture.filter { it.type == com.deanxworld.domain.model.CultureEntityType.PROFESSION && it.holderId == c.id }.forEach {
                Text("Holds the title: ${it.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
            culture.firstOrNull { it.type == com.deanxworld.domain.model.CultureEntityType.GUILD && it.roleId == c.roleId }?.let {
                Text("Member of the ${it.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (c != null && snapshot.civic.government?.leaderId == c.id) {
            Text("${snapshot.civic.government!!.form.leaderTitle} of the island", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        if (c != null) {
            Text(
                "Style: ${c.methodStyle.name.lowercase().replaceFirstChar { it.uppercase() }} · ${c.scaleStyle.name.lowercase().replaceFirstChar { it.uppercase() }}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        tick.let { }
        val now = when {
            r == null -> ""
            r.state == Roamer.State.CHAT -> {
                val other = snapshot.citizens.firstOrNull { it.id == r.partner }
                val otherRole = other?.let { o -> snapshot.roles.firstOrNull { it.id == o.roleId }?.name }
                "Exchanging ideas with ${other?.name ?: "a neighbour"}" + (otherRole?.let { " ($it)" } ?: "")
            }
            else -> r.doing
        }
        if (now.isNotEmpty()) Text("Now: $now", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
        val task = when {
            project == null -> "No project right now: roaming their usual places"
            project.workRequired == Long.MAX_VALUE -> project.title
            else -> "${project.title} · ${((progress[project.id] ?: 0f) * 100).toInt()}%"
        }
        Text("Assigned: $task", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = 6.dp)) {
            if (following) OutlinedButton(onClick = onFollow) { Text("Stop following") }
            else FilledTonalButton(onClick = onFollow) { Text("Follow") }
        }
    }
}

@Composable
private fun ThingCardView(
    card: com.deanxworld.ui.world.island.ThingCard, onOpenWork: (Long) -> Unit, onOpenArchive: () -> Unit, onClose: () -> Unit, modifier: Modifier,
    onReadNote: ((String) -> Unit)? = null,
) {
    InspectorShell(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(card.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        if (card.subtitle.isNotBlank()) {
            Text(card.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        }
        for ((label, value) in card.rows) {
            Row(Modifier.padding(vertical = 1.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
                Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(end = 8.dp))
            }
        }
        card.workCommandId?.let { id ->
            FilledTonalButton(onClick = { onOpenWork(id) }, modifier = Modifier.padding(top = 6.dp)) { Text("Read its dedication") }
        }
        if (card.opensArchive) {
            FilledTonalButton(onClick = onOpenArchive, modifier = Modifier.padding(top = 6.dp)) { Text("Open the Knowledge Archive") }
        }
        // Phase 8A hook, opened in 8B: the creation's Story & Design Note.
        if (card.noteRef != null && onReadNote != null) {
            FilledTonalButton(onClick = { onReadNote(card.noteRef) }, modifier = Modifier.padding(top = 6.dp)) { Text("Read Story & Design Note (Gemini)") }
        }
    }
}

/** Phase 8B: a creation's Story & Design Note (Gemini, cached; or the honest offline note), with Copy and PDF. */
@Composable
private fun CreationNoteSheet(ref: String, read: suspend (String) -> com.deanxworld.domain.usecase.CreationNoteUseCase.Note?, onClose: () -> Unit) {
    var note by remember(ref) { mutableStateOf<com.deanxworld.domain.usecase.CreationNoteUseCase.Note?>(null) }
    var done by remember(ref) { mutableStateOf(false) }
    LaunchedEffect(ref) { note = read(ref); done = true }
    val actions = com.deanxworld.ui.export.rememberDeliverableActions()
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxWidth(0.94f).then(Modifier.heightIn(max = 680.dp)), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
                val n = note
                when {
                    n == null && !done -> Text("Gathering the designers' story…", style = MaterialTheme.typography.bodyMedium)
                    n == null -> Text("This note could not be found.", style = MaterialTheme.typography.bodyMedium)
                    else -> {
                        Text(
                            if (n.source == com.deanxworld.domain.usecase.FrontierPaperUseCase.GEMINI) "Story & Design Note" + (if (n.cached) " · saved" else "") else "Offline note",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        com.deanxworld.ui.export.DeliverableButtons(actions, n.markdown, com.deanxworld.ui.export.MarkdownPdf.Doc(n.title, n.markdown, "Dean x World · Citizen-Conceived"))
                        com.deanxworld.ui.export.MarkdownText(n.markdown, Modifier.padding(top = 6.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onClose) { Text("Close") } }
            }
        }
    }
}
