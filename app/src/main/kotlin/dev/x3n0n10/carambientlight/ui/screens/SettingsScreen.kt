package dev.x3n0n10.carambientlight.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.x3n0n10.carambientlight.protocol.LedProtocol

@Composable
fun SettingsScreen(
    selectedZone: String,
    zonesEnabled: Map<String, Boolean>,
    onZoneEnabledChange: (zone: String, enabled: Boolean) -> Unit,
    onOpenFactorySetup: () -> Unit,
) {
    Column(modifier = Modifier.padding(24.dp)) {
        SettingsSectionLabel("Zones")
        Text(
            "Disable a zone to hide it from the zone picker on the main screen - handy if " +
                "your kit doesn't have all three wired up. The zone you're currently on " +
                "can't be disabled.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        HorizontalDivider()
        LedProtocol.ZONES.forEachIndexed { index, zone ->
            val isActive = zone == selectedZone
            val isEnabled = zonesEnabled.getOrElse(zone) { true }
            SettingsRow(
                title = "Zone ${index + 1}",
                description = when {
                    isActive -> "Currently selected - can't be disabled"
                    isEnabled -> "Enabled"
                    else -> "Disabled"
                },
            ) {
                Switch(checked = isEnabled, onCheckedChange = { onZoneEnabledChange(zone, it) }, enabled = !isActive)
            }
            HorizontalDivider()
        }

        Spacer(Modifier.height(28.dp))
        SettingsSectionLabel("Installer setup")
        SettingsRow(
            title = "Strip config, DIP switches, key learning…",
            description = "Hardware-level settings for installing/wiring the light - not needed day to day.",
        ) {
            OutlinedButton(onClick = onOpenFactorySetup) { Text("Open") }
        }
        HorizontalDivider()
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
}

/** One labeled row with a trailing control - the shared layout for every setting on
 *  this screen. */
@Composable
private fun SettingsRow(title: String, description: String, trailing: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}
