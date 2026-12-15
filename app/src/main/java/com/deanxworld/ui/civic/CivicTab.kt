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

private data class RoleRow(
    val id: String, val name: String, val tier: Int, val lineage: String?, val count: Int,
    val avgLevel: Int, val maxLevel: Int, val theoreticalPct: Int, val monumentalPct: Int, val busy: Int,
)

/** Roles and their lineage: who exists, where each specialist came from, and how they lean. */
@Composable
fun CivicTab(s: WorldSnapshot) {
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
