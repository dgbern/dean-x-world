package com.deanxworld.ui.chronicle

import androidx.compose.foundation.horizontalScroll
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
}

/** The world's history, newest first. Routine project-start and catch-up lines are left to the dev screen. */
@Composable
fun ChronicleTab(events: List<SimEvent>) {
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val shown = events.filter { e ->
        filter.types?.contains(e.type) ?: (e.type != PROJECT_STARTED && e.type != CATCH_UP)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Filter.entries.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (shown.isEmpty()) item {
                Text("Nothing here yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(shown, key = { it.id }) { e ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(TimeScale.formatWorld(e.worldTimeMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(e.message, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
