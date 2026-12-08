package com.sketchbook.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sketchbook.app.drawing.BlendModes
import com.sketchbook.app.model.LayerBlendMode
import kotlin.math.roundToInt

/** Blend groups, in the order the iOS Layer Options sheet lists them. */
private val BLEND_GROUPS: List<List<LayerBlendMode>> = listOf(
    listOf(LayerBlendMode.NORMAL),
    listOf(LayerBlendMode.MULTIPLY, LayerBlendMode.DARKEN, LayerBlendMode.COLOR_BURN),
    listOf(LayerBlendMode.SCREEN, LayerBlendMode.LIGHTEN, LayerBlendMode.COLOR_DODGE, LayerBlendMode.ADD),
    listOf(LayerBlendMode.OVERLAY, LayerBlendMode.SOFT_LIGHT, LayerBlendMode.HARD_LIGHT),
    listOf(LayerBlendMode.DIFFERENCE, LayerBlendMode.EXCLUSION),
    listOf(LayerBlendMode.HUE, LayerBlendMode.SATURATION, LayerBlendMode.COLOR, LayerBlendMode.LUMINOSITY),
)

/**
 * Layer Options: opacity, the 17 blend modes, clipping mask, merge down and
 * clear. Opacity snapshots once per drag so one undo restores the start value.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerOptionsSheet(vm: EditorViewModel, index: Int, onDismiss: () -> Unit) {
    val layer = vm.page.layers.getOrNull(index) ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var dragging by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Layer Options", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.weight(1f))
                Text(layer.name, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }

            // Opacity
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Opacity", fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text("${(layer.opacity * 100).roundToInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = layer.opacity,
                onValueChange = {
                    vm.setLayerOpacity(index, it, snapshotFirst = !dragging)
                    dragging = true
                },
                onValueChangeFinished = { dragging = false },
                valueRange = 0f..1f,
            )

            // Clipping mask
            if (index > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Clipping Mask", fontWeight = FontWeight.Medium)
                        Text(
                            "Show this layer only where the layer below has paint.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = layer.isClipped, onCheckedChange = { vm.toggleClipping(index) })
                }
            }

            HorizontalDivider()
            Text("BLEND MODE", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!BlendModes.isSupported(LayerBlendMode.COLOR_BURN)) {
                Text(
                    "Some blend modes need Android 10 or later and draw as Normal on this device.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BLEND_GROUPS.forEachIndexed { gi, group ->
                if (gi > 0) HorizontalDivider(Modifier.padding(vertical = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                group.forEach { mode ->
                    val selected = layer.blendMode == mode
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else Color.Transparent
                            )
                            .clickable { vm.setBlendMode(index, mode) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(width = 30.dp, height = 22.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(mode.badge, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(mode.title, modifier = Modifier.weight(1f))
                        if (selected) Icon(Icons.Filled.Check, null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { vm.mergeDown(index); onDismiss() },
                    enabled = index > 0 && !vm.page.layers[index - 1].isLocked,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.AutoMirrored.Filled.CallMerge, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Merge Down")
                }
                OutlinedButton(
                    onClick = { vm.clearLayer(index) },
                    enabled = !layer.isLocked,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.LayersClear, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Layer")
                }
            }
        }
    }
}
