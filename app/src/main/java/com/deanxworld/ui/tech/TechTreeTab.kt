package com.deanxworld.ui.tech

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.ui.common.Dot
import com.deanxworld.ui.common.SectionTitle
import com.deanxworld.ui.common.Tag

private fun statusColor(s: TechStatus) = when (s) {
    TechStatus.UNLOCKED -> Color(0xFF30A46C)
    TechStatus.RESEARCHING -> Color(0xFF0090FF)
    TechStatus.AVAILABLE -> Color(0xFFE5A000)
    TechStatus.LOCKED -> Color(0xFF8B8D98)
}

@Composable
fun TechTreeTab(s: WorldSnapshot) {
    val state = remember(s) { s.techStates.associateBy { it.techId } }
    val progress = remember(s) {
        s.projects.filter { it.status == ProjectStatus.ACTIVE && it.techId != null }
            .associate { it.techId!! to (if (it.workRequired > 0) (it.workDone * 100 / it.workRequired).toInt() else 0) }
    }
    val unlocked = state.values.count { it.status == TechStatus.UNLOCKED }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            SectionTitle("Progress")
            Text("$unlocked of ${TechCatalog.nodes.size} discoveries", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        TechCatalog.nodes.groupBy { it.era }.forEach { (era, nodes) ->
            item { SectionTitle("Era $era · ${TechCatalog.eraName(era)}") }
            items(nodes, key = { it.id }) { node ->
                val st = state[node.id]
                val status = st?.status ?: TechStatus.LOCKED
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(statusColor(status), 10)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(node.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            if (node.isPrototype) Tag("Prototype", MaterialTheme.colorScheme.tertiary)
                            if (node.id in s.focusTechIds) Tag("Decree", Color(0xFFE5A000))
                        }
                        val parts = buildList {
                            if (node.prerequisites.isNotEmpty()) add("needs " + node.prerequisites.joinToString { TechCatalog.byId[it]?.name ?: it })
                            node.specialistRoleId?.let { add("specialist: ${SynthesisCatalog.name(it)}") }
                            st?.unlockedAtWorldMs?.let { add(TimeScale.formatWorld(it)) }
                        }
                        if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        when (status) {
                            TechStatus.RESEARCHING -> "${progress[node.id] ?: 0}%"
                            else -> status.name.lowercase()
                        },
                        style = MaterialTheme.typography.labelMedium, color = statusColor(status),
                    )
                }
            }
        }
        item { Text("", Modifier.padding(12.dp)) }
    }
}
