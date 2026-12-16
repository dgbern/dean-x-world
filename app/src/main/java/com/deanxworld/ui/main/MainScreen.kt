package com.deanxworld.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material.icons.filled.Email
import androidx.compose.foundation.clickable
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.usecase.DigestUseCase
import com.deanxworld.ui.chronicle.ChronicleTab
import com.deanxworld.ui.civic.CivicTab
import com.deanxworld.ui.projects.ProjectsTab
import com.deanxworld.ui.projects.WorkViewer
import com.deanxworld.ui.tech.TechTreeTab
import com.deanxworld.ui.world.WorldTab

enum class Tab(val label: String, val icon: ImageVector) {
    WORLD("World", Icons.Filled.Place),
    CIVIC("Civic", Icons.Filled.Person),
    PROJECTS("Projects", Icons.Filled.Build),
    TECH("Tech Tree", Icons.Filled.Star),
    CHRONICLE("Chronicle", Icons.AutoMirrored.Filled.List),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: MainUiState,
    onIssue: (String) -> Unit,
    onDismissReply: () -> Unit,
    onOpenDigest: () -> Unit,
    onDismissDigest: () -> Unit,
    debugContent: @Composable (Modifier) -> Unit,
    onOpenWork: (Long?) -> Unit = {},
    onRevise: (Long, String) -> Unit = { _, _ -> },
    onForgetPreference: (Long) -> Unit = {},
    onDismissNotice: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onCloseChat: () -> Unit = {},
    loadElders: suspend (Int, Int) -> List<com.deanxworld.domain.model.Elder> = { _, _ -> emptyList() },
    countElders: suspend () -> Int = { 0 },
    frontier: com.deanxworld.ui.tech.FrontierUi = com.deanxworld.ui.tech.FrontierUi(),
    expandBulletin: suspend (com.deanxworld.domain.usecase.CultureView.Bulletin) -> com.deanxworld.domain.usecase.BulletinUseCase.Article? = { null },
    onCanopy: (Int) -> Unit = {},
    readNote: (suspend (String) -> com.deanxworld.domain.usecase.CreationNoteUseCase.Note?)? = null,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.WORLD) }
    var showArchive by rememberSaveable { mutableStateOf(false) }
    var showDebug by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showDebug) { showDebug = false }
    val snapshot = state.snapshot

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (showDebug) "Developer" else tab.label, fontWeight = FontWeight.SemiBold)
                        if (snapshot != null) {
                            Text(
                                "${TimeScale.formatWorld(snapshot.world.worldTimeMs)} · ${TechCatalog.eraName(snapshot.world.currentEra)} · ${snapshot.citizens.size} people",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (showDebug) IconButton(onClick = { showDebug = false }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (!showDebug) IconButton(onClick = onOpenDigest) { Icon(Icons.Filled.Info, "Prophet's digest") }
                    IconButton(onClick = { showDebug = !showDebug }) { Icon(Icons.Filled.Settings, "Developer tools") }
                },
            )
        },
        bottomBar = {
            if (!showDebug) NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        },
    ) { padding ->
        if (showDebug) {
            debugContent(Modifier.padding(padding))
            return@Scaffold
        }
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (snapshot == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else {
                    when (tab) {
                        Tab.WORLD -> WorldTab(snapshot, state.events, { onOpenWork(it) }, state.landmarkWorks, state.remodels, onOpenArchive = { showArchive = true }, onCanopy = onCanopy, readNote = readNote)
                        Tab.CIVIC -> CivicTab(snapshot, loadElders, countElders)
                        Tab.PROJECTS -> ProjectsTab(snapshot, state.commands, state.preferences, onOpenWork, onForgetPreference)
                        Tab.TECH -> TechTreeTab(snapshot, frontier)
                        Tab.CHRONICLE -> ChronicleTab(state.events, snapshot, expandBulletin)
                    }
                }
                state.digest?.let { DigestCard(it, onDismissDigest, Modifier.align(Alignment.TopCenter).padding(12.dp)) }
            }
            if (!state.chatOpen) {
                if (state.sending) {
                    Listening(Modifier.padding(horizontal = 16.dp))
                } else {
                    state.lastProphet?.let { ProphetLine(it, onOpenChat, onDismissReply) }
                }
            }
            state.notice?.let { Notice(it, onDismissNotice) }
            HorizontalDivider()
            ChatInput(
                state.sending, onIssue, Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                leading = { IconButton(onClick = onOpenChat) { Icon(Icons.Filled.Email, "Open the conversation") } },
            )
        }
    }
    if (state.chatOpen && !showDebug) {
        ProphetChatSheet(state.messages, state.sending, onIssue, { onOpenWork(it) }, onCloseChat)
    }
    // Phase 6A: the unified Knowledge Archive, opened from the Library; works open in the reader above it.
    if (showArchive && !showDebug && snapshot != null) {
        com.deanxworld.ui.archive.KnowledgeArchive(snapshot, state.commands, { onOpenWork(it) }, { showArchive = false })
    }
    // The reader covers the whole screen, above the bars, and handles its own insets.
    if (!showDebug) {
                state.openCommandId?.let { id ->
                    state.commands.firstOrNull { it.id == id }?.let { c ->
                        WorkViewer(
                            command = c,
                            artifacts = state.openArtifacts,
                            revisionActive = state.commands.firstOrNull { it.parentCommandId == id && it.status == CommandStatus.ACTIVE },
                            onRevise = { onRevise(id, it) },
                            onClose = { onOpenWork(null) },
                        )
                    }
                }
    }
    }
}

@Composable
private fun Notice(text: String, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}

@Composable
private fun DigestCard(digest: DigestUseCase.Digest, onDismiss: () -> Unit, modifier: Modifier) {
    val d = digest.summary
    Card(
        modifier.fillMaxWidth().heightIn(max = 520.dp),
        elevation = CardDefaults.cardElevation(6.dp),
    ) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
            Text("The Prophet's Executive Digest", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "${TimeScale.formatWorld(d.fromWorldMs)} → ${TimeScale.formatWorld(d.toWorldMs)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))
            Text(digest.speech, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(12.dp))
            Fact("Time away", TimeScale.formatWorldSpan(d.elapsedWorldMs))
            Fact("Era", d.eraName + if (d.erasEntered.isNotEmpty()) " (new)" else "")
            Fact("Discoveries", d.techsUnlocked.size.toString())
            Fact("Skill level-ups", d.levelUps.toString())
            if (d.seeded.isNotEmpty() || d.upskilled.isNotEmpty()) {
                Heading("New specialists")
                (d.seeded + d.upskilled).takeLast(6).forEach { Bullet(it) }
            }
            if (d.prototypeSuccesses.isNotEmpty() || d.prototypeFailures.isNotEmpty()) {
                Heading("Prototypes · ${d.prototypeSuccesses.size} succeeded, ${d.prototypeFailures.size} failed")
                (d.prototypeSuccesses.map { "✓ $it" } + d.prototypeFailures.map { "✗ $it" }).take(6).forEach { Bullet(it) }
            }
            d.government?.let { Fact("Government", it) }
            if (d.civic.isNotEmpty()) {
                Heading("Towns and government")
                d.civic.takeLast(8).forEach { Bullet(it) }
            }
            if (d.creations.isNotEmpty()) {
                Heading("The people's own ideas")
                d.creations.takeLast(8).forEach { line ->
                    val tag = com.deanxworld.domain.engine.FreeWillPlanner.AI_TAG
                    if (line.contains(tag)) Row(verticalAlignment = Alignment.CenterVertically) {
                        com.deanxworld.ui.chronicle.AiBadge()
                        Text(line.replace(tag, ""), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 1.dp))
                    } else Bullet(line)
                }
            }
            if (d.policies.isNotEmpty()) {
                Heading("Policies passed")
                d.policies.takeLast(4).forEach { Bullet(it) }
            }
            if (d.retirements.isNotEmpty()) {
                Heading("Hall of Elders · ${d.retirements.size} retired")
                d.retirements.takeLast(4).forEach { Bullet(it) }
            }
            if (d.activeCommands.isNotEmpty() || d.completedCommands.isNotEmpty()) {
                Heading("Your decrees")
                d.completedCommands.forEach { Bullet("✓ \"${it.text}\" fulfilled") }
                d.activeCommands.forEach { Bullet("\"${it.command.text}\" · ${it.progressPct}% · ${it.note}") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Continue") }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Spacer(Modifier.size(10.dp))
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        // The label keeps its width; a long value (a government's full title) wraps on the right.
        Text(label, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

@Composable
private fun Bullet(text: String) {
    Text("• $text", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 1.dp))
}

/** The Prophet's latest words above the input bar; tap to open the whole conversation. */
@Composable
private fun ProphetLine(m: com.deanxworld.domain.model.ProphetMessage, onOpenChat: () -> Unit, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable(onClick = onOpenChat),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("The Prophet", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    m.source?.let { SourceBadge(it) }
                    actionLabel(m.actionType)?.let {
                        Spacer(Modifier.width(6.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(m.text, style = MaterialTheme.typography.bodySmall, maxLines = 5)
            }
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}
