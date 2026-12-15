package com.deanxworld.ui.world

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.ui.common.Dot
import com.deanxworld.ui.common.RoleColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorldTab(snapshot: WorldSnapshot, dark: Boolean) {
    Box(Modifier.fillMaxSize()) {
        WorldCanvas(snapshot, dark)
        FlowRow(
            Modifier.align(Alignment.BottomStart).padding(10.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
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
}
