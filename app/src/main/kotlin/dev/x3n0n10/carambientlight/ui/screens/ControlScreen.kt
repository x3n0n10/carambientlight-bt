package dev.x3n0n10.carambientlight.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.x3n0n10.carambientlight.LedUiState
import dev.x3n0n10.carambientlight.protocol.Effects
import dev.x3n0n10.carambientlight.protocol.LedProtocol
import dev.x3n0n10.carambientlight.ui.ResponsiveContent

/** A handful of quick-pick swatches - plain, single-tap alternatives to dragging all
 *  three RGB sliders for the colours people reach for most. */
private val QUICK_COLORS = listOf(
    Triple(255, 255, 255), Triple(255, 0, 0), Triple(255, 128, 0), Triple(255, 255, 0),
    Triple(0, 255, 0), Triple(0, 255, 255), Triple(0, 0, 255), Triple(255, 0, 255),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ControlScreen(
    state: LedUiState,
    onPowerChange: (Boolean) -> Unit,
    onZoneSelected: (String) -> Unit,
    onColorChange: (red: Int, green: Int, blue: Int) -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onSpeedChange: (Int) -> Unit,
    onEffectSelected: (Int) -> Unit,
) {
    ResponsiveContent(scrollable = true) {
        Column(modifier = Modifier.padding(24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Power", style = MaterialTheme.typography.titleMedium)
                Switch(checked = state.power, onCheckedChange = onPowerChange)
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Zone")
            if (LedProtocol.ZONES.size > 1) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    LedProtocol.ZONES.forEachIndexed { index, zone ->
                        val isSelected = state.selectedZone == zone
                        SegmentedButton(
                            selected = isSelected,
                            onClick = { onZoneSelected(zone) },
                            enabled = isSelected || state.zonesEnabled.getOrElse(zone) { true },
                            shape = SegmentedButtonDefaults.itemShape(index, LedProtocol.ZONES.size),
                        ) {
                            Text("Zone ${index + 1}")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            val (red, green, blue) = state.selectedZoneColor
            ColorPreview(red, green, blue)
            Spacer(Modifier.height(8.dp))
            LabeledSlider(label = "Red", value = red, onValueChange = { onColorChange(it, green, blue) })
            LabeledSlider(label = "Green", value = green, onValueChange = { onColorChange(red, it, blue) })
            LabeledSlider(label = "Blue", value = blue, onValueChange = { onColorChange(red, green, it) })
            Spacer(Modifier.height(8.dp))
            QuickColorRow(onPick = { r, g, b -> onColorChange(r, g, b) })

            Spacer(Modifier.height(28.dp))
            SectionLabel("Brightness")
            PercentSlider(value = state.brightness, onValueChange = onBrightnessChange)

            Spacer(Modifier.height(20.dp))
            SectionLabel("Speed")
            PercentSlider(value = state.speed, onValueChange = onSpeedChange)

            Spacer(Modifier.height(28.dp))
            SectionLabel("Effects")
            EffectPicker(selectedEffect = state.selectedEffect, onEffectSelected = onEffectSelected)
        }
    }
}

@Composable
private fun ColorPreview(red: Int, green: Int, blue: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).background(
            color = Color(red, green, blue),
            shape = RoundedCornerShape(8.dp),
        ),
    ) {}
}

@Composable
private fun QuickColorRow(onPick: (Int, Int, Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((r, g, b) in QUICK_COLORS) {
            Column(
                modifier = Modifier
                    .size(32.dp)
                    .background(color = Color(r, g, b), shape = CircleShape)
                    .clickable { onPick(r, g, b) },
            ) {}
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectPicker(selectedEffect: Int?, onEffectSelected: (Int) -> Unit) {
    Column {
        for (category in Effects.categories) {
            Text(
                category.label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until category.count) {
                    val index = category.startIndex + i
                    FilterChip(
                        selected = selectedEffect == index,
                        onClick = { onEffectSelected(index) },
                        label = { Text("${i + 1}") },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun LabeledSlider(label: String, value: Int, onValueChange: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text("$value", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt()) },
            valueRange = 0f..255f,
        )
    }
}

@Composable
private fun PercentSlider(value: Int, onValueChange: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$value%", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt()) },
            valueRange = 0f..100f,
        )
    }
}
