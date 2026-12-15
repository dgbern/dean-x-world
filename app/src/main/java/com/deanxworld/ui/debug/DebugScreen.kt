package com.deanxworld.ui.debug

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.engine.TimeScale

private const val HOUR_MS = 3_600_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugScreen(
    state: DebugUiState,
    onAdvanceDays: (Long) -> Unit,
    onPretendAway: (Long) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Simulation debug", style = MaterialTheme.typography.titleLarge)
            if (state.loading) Text("Catching up…", style = MaterialTheme.typography.bodySmall)
        }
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
                    OutlinedButton(enabled = !state.busy, onClick = { onAdvanceDays(TimeScale.DAYS_PER_YEAR) }) { Text("+1 year") }
                }
                Text("Pretend I was away", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !state.busy, onClick = { onPretendAway(HOUR_MS) }) { Text("1 h") }
                    OutlinedButton(enabled = !state.busy, onClick = { onPretendAway(24 * HOUR_MS) }) { Text("24 h") }
                    OutlinedButton(enabled = !state.busy, onClick = { onPretendAway(7 * 24 * HOUR_MS) }) { Text("7 days") }
                }
                TextButton(enabled = !state.busy, onClick = onReset) { Text("Reset world") }
            }
        }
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
        item { Text("Recent events", style = MaterialTheme.typography.titleMedium) }
        items(state.events, key = { it.id }) { e ->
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
