package com.deanxworld.ui.debug

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deanxworld.domain.imagination.ImaginationBudget

/**
 * Phase 8B Settings: the AI imagination mind. Its own daily budget; the Prophet's chat, research
 * and PDFs never use it and are never blocked by it.
 */
@Composable
fun ImaginationCard(
    b: ImaginationBudget,
    thinking: Boolean,
    onEnabled: (Boolean) -> Unit,
    onLimit: (Int) -> Unit,
    onThinkNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AI Imagination (Gemini)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(if (b.enabled) "Citizens dream up ideas every few minutes while the app is open" else "Paused: only the people's own ideas",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = b.enabled, onCheckedChange = onEnabled)
            }
            Text("${b.usedToday} / ${b.dailyLimit} AI thoughts used today", style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            var limit by remember(b.dailyLimit) { mutableFloatStateOf(b.dailyLimit.toFloat()) }
            Text("Daily limit: ${limit.toInt()}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
            Slider(
                value = limit,
                onValueChange = { limit = it.coerceIn(0f, ImaginationBudget.MAX_LIMIT.toFloat()) },
                onValueChangeFinished = { onLimit(limit.toInt()) },
                valueRange = 0f..ImaginationBudget.MAX_LIMIT.toFloat(),
            )
            Text("Chat, research and PDFs never count toward this.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton(onClick = onThinkNow, enabled = !thinking, modifier = Modifier.padding(top = 6.dp)) {
                Text(if (thinking) "Thinking…" else "Trigger 1 Citizen Thought Now")
            }
            b.lastOutcome?.let {
                Text("Last: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
