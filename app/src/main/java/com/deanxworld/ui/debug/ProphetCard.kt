package com.deanxworld.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.deanxworld.data.prophet.ProphetSettings
import com.deanxworld.domain.prophet.ProphetStatus

/** Phase 4: Gemini on/off, which key is in use (masked), a key override, and the last call's outcome. */
@Composable
fun ProphetCard(
    settings: ProphetSettings.State,
    status: ProphetStatus,
    onEnabled: (Boolean) -> Unit,
    onSaveKey: (String?) -> Unit,
    onTest: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Prophet · Gemini", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "The simulation never calls the API. Decrees, digests, finished works and taste rules do; " +
                            "on any failure the offline Prophet answers instead.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.enabled, onCheckedChange = onEnabled)
            }
            val keySource = when {
                settings.hasOverride -> "override ${settings.keyHint}"
                settings.hasBuiltInKey -> "built-in (local.properties) ${settings.keyHint}"
                else -> "none: add GEMINI_API_KEY to local.properties or set an override"
            }
            Text("Key: $keySource", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            val last = when (status.lastRemoteOk) {
                null -> "no calls yet"
                true -> "${status.lastCall}: Gemini answered"
                false -> "${status.lastCall}: offline fallback (${status.lastError ?: "unknown"})"
            }
            Text("Last call: $last", style = MaterialTheme.typography.bodySmall)

            var key by remember { mutableStateOf("") }
            OutlinedTextField(
                value = key, onValueChange = { key = it.trim() },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text("API key override (optional)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onSaveKey(key); key = "" }, enabled = key.length >= 10) { Text("Save override") }
                TextButton(onClick = { onSaveKey(null) }, enabled = settings.hasOverride) { Text("Clear override") }
                OutlinedButton(onClick = onTest) { Text("Test") }
            }
        }
    }
}
