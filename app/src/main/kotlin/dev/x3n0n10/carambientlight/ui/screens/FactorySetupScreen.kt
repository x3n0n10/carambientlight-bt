package dev.x3n0n10.carambientlight.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.x3n0n10.carambientlight.FactorySetupUiState
import dev.x3n0n10.carambientlight.protocol.FactorySetup
import dev.x3n0n10.carambientlight.ui.ResponsiveContent

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FactorySetupScreen(
    state: FactorySetupUiState,
    onStripCountChange: (FactorySetup.Strip, Int) -> Unit,
    onMainDirectionChange: (Boolean) -> Unit,
    onSecondaryDirectionChange: (Boolean) -> Unit,
    onFrontDirectionChange: (Boolean) -> Unit,
    onFrontRightDirectionChange: (Boolean) -> Unit,
    onRearDirectionChange: (Boolean) -> Unit,
    onRearRightDirectionChange: (Boolean) -> Unit,
    onMicSensitivityChange: (Boolean) -> Unit,
    onKeyLearningTriggered: (Int) -> Unit,
    onShowStyleTest: (FactorySetup.ShowStyleTest) -> Unit,
    onDoorSwapSelected: (Int) -> Unit,
    onDipNineBitChange: (Boolean) -> Unit,
    onDipCarTypeToggle: (Int, Boolean) -> Unit,
    onDipFeatureToggle: (Int, Boolean) -> Unit,
    onFactoryReset: () -> Unit,
) {
    var showResetConfirm by remember { mutableStateOf(false) }

    ResponsiveContent(scrollable = true) {
        Column(modifier = Modifier.padding(24.dp)) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "These are the same installer-level settings the official app hides " +
                        "behind a PIN screen - here, just an honest warning instead: they " +
                        "reconfigure how the light's hardware is wired up. Nothing here can " +
                        "damage the device, but a wrong value can make effects look wrong " +
                        "(backwards, wrong length) until corrected.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp),
                )
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("LED strip configuration")
            if (!state.hasReceivedStripConfig) {
                Text(
                    "Reading current configuration from the device…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            StripRow(
                label = "Main",
                count = state.mainCount,
                reversed = state.mainReversed,
                onCountChange = { onStripCountChange(FactorySetup.Strip.MAIN, it) },
                onReversedChange = onMainDirectionChange,
            )
            StripRow(
                label = "Secondary",
                count = state.secondaryCount,
                reversed = state.secondaryReversed,
                onCountChange = { onStripCountChange(FactorySetup.Strip.SECONDARY, it) },
                onReversedChange = onSecondaryDirectionChange,
            )
            StripRow(
                label = "Front",
                count = state.frontCount,
                reversed = state.frontReversed,
                reversedLabel = if (state.isNewStyleHardware) "Left reversed" else "Reversed",
                onCountChange = { onStripCountChange(FactorySetup.Strip.FRONT, it) },
                onReversedChange = onFrontDirectionChange,
            )
            if (state.isNewStyleHardware) {
                DirectionSwitch("Front right reversed", state.frontRightReversed, onFrontRightDirectionChange)
            }
            StripRow(
                label = "Rear",
                count = state.rearCount,
                reversed = state.rearReversed,
                reversedLabel = if (state.isNewStyleHardware) "Left reversed" else "Reversed",
                onCountChange = { onStripCountChange(FactorySetup.Strip.REAR, it) },
                onReversedChange = onRearDirectionChange,
            )
            if (state.isNewStyleHardware) {
                DirectionSwitch("Rear right reversed", state.rearRightReversed, onRearRightDirectionChange)
            }

            Spacer(Modifier.height(28.dp))
            SectionLabel("MIC sensitivity")
            DirectionSwitch("High sensitivity", state.micHighSensitivity, onMicSensitivityChange)

            Spacer(Modifier.height(28.dp))
            SectionLabel("Key learning")
            Text(
                "Puts the controller in learning mode for the chosen slot - e.g. a " +
                    "physical button or car signal wire.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (slot in 0 until 4) {
                    FilterChip(
                        selected = state.learningSlot == slot,
                        onClick = { onKeyLearningTriggered(slot) },
                        label = { Text("Slot ${slot + 1}") },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                learningStatusText(state),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(28.dp))
            SectionLabel("Self-test")
            Text(
                "Streamer sweeps a colour across the whole car; door colour flashes " +
                    "each door red/green/blue/pink so you can confirm wiring. If a door " +
                    "shows the wrong colour, cycle the door swap presets below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onShowStyleTest(FactorySetup.ShowStyleTest.STREAMER) }) { Text("Streamer test") }
                OutlinedButton(onClick = { onShowStyleTest(FactorySetup.ShowStyleTest.DOOR_COLOR) }) { Text("Door colour test") }
            }
            Spacer(Modifier.height(8.dp))
            Text("Door swap preset", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in 0 until 4) {
                    OutlinedButton(onClick = { onDoorSwapSelected(option) }) { Text("${option + 1}") }
                }
            }

            Spacer(Modifier.height(28.dp))
            SectionLabel("Virtual DIP switches")
            Text(
                "Emulates the physical DIP-switch bank older hardware used for car-model " +
                    "configuration. What any individual position does is documented only " +
                    "in a paper manual specific to your car model - not recoverable from " +
                    "the app, so these are just numbered.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            DirectionSwitch("9-bit mode", state.nineBitDip, onDipNineBitChange)
            Spacer(Modifier.height(8.dp))
            Text("Car type", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.dipCarType.forEachIndexed { index, value ->
                    FilterChip(selected = value, onClick = { onDipCarTypeToggle(index, !value) }, label = { Text("${index + 1}") })
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Features", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.dipFeatures.forEachIndexed { index, value ->
                    FilterChip(selected = value, onClick = { onDipFeatureToggle(index, !value) }, label = { Text("${index + 1}") })
                }
            }

            Spacer(Modifier.height(28.dp))
            SectionLabel("Factory reset")
            Text(
                "Resets the light's own configuration to firmware defaults - strip " +
                    "counts, directions, and DIP bits above included.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { showResetConfirm = true }) { Text("Factory reset") }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Factory reset?") },
            text = { Text("This resets the light's configuration to firmware defaults. Continue?") },
            confirmButton = {
                Button(onClick = { showResetConfirm = false; onFactoryReset() }) { Text("Reset") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

private fun learningStatusText(state: FactorySetupUiState): String = when {
    state.learningSlot != null -> "Learning slot ${state.learningSlot + 1}…"
    state.learnResult == FactorySetup.LearnResult.SUCCESS -> "Learning succeeded"
    state.learnResult == FactorySetup.LearnResult.FAILURE -> "Learning failed"
    state.learnResult == FactorySetup.LearnResult.UNSUPPORTED -> "Not supported by this hardware"
    else -> "Tap a slot to start"
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun DirectionSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StripRow(
    label: String,
    count: Int,
    reversed: Boolean,
    onCountChange: (Int) -> Unit,
    onReversedChange: (Boolean) -> Unit,
    reversedLabel: String = "Reversed",
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(90.dp))
            OutlinedTextField(
                value = count.toString(),
                onValueChange = { text -> text.filter(Char::isDigit).toIntOrNull()?.let { onCountChange(it.coerceIn(0, 200)) } },
                label = { Text("LEDs") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.width(120.dp),
            )
        }
        DirectionSwitch(reversedLabel, reversed, onReversedChange)
        HorizontalDivider()
    }
}
