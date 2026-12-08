package com.sketchbook.app.ui.editor

import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sketchbook.app.drawing.Adjustments
import com.sketchbook.app.model.LayerBlendMode
import com.sketchbook.app.model.ShapeKind
import kotlin.math.roundToInt

// ---------------------------------------------------------------- Shapes picker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShapesPickerSheet(vm: EditorViewModel, onDismiss: () -> Unit) {
    var showFillColor by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Shapes", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(
                "Drag on the canvas to place the shape, then move, resize, rotate or flip it.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ShapeKind.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { s ->
                        val selected = vm.shapeKind == s
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    else Color.Transparent
                                )
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(11.dp)
                                )
                                .clickable { vm.shapeKind = s; vm.toolMode = ToolMode.SHAPE },
                        ) { Text(s.title, fontSize = 12.sp) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Text("OUTLINE", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Width")
                Spacer(Modifier.width(12.dp))
                Slider(
                    value = vm.shapeStrokeWidth, onValueChange = { vm.shapeStrokeWidth = it },
                    valueRange = 1f..40f, modifier = Modifier.weight(1f)
                )
                Text("${vm.shapeStrokeWidth.toInt()} pt")
            }

            Text("FILL", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Fill shape")
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = vm.shapeFillColor,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(32.dp).clickable(enabled = vm.shapeKind.canFill) {
                        showFillColor = true
                    },
                ) {}
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = vm.shapeFillEnabled && vm.shapeKind.canFill,
                    onCheckedChange = { vm.shapeFillEnabled = it },
                    enabled = vm.shapeKind.canFill,
                )
            }
        }
    }
    if (showFillColor) ColorPickerDialog(
        initial = vm.shapeFillColor,
        onDismiss = { showFillColor = false },
        onPick = { vm.shapeFillColor = it },
    )
}

// ---------------------------------------------------------------- Color picker

private val PALETTE = listOf(
    0xFF111418, 0xFF5B5F66, 0xFF9AA0A6, 0xFFFFFFFF,
    0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047,
    0xFF1E88E5, 0xFF3949AB, 0xFF8E24AA, 0xFFD81B60,
    0xFF6D4C41, 0xFF00897B, 0xFF00ACC1, 0xFFC0CA33,
).map { Color(it) }

@Composable
fun ColorPickerDialog(
    initial: Color,
    onDismiss: () -> Unit,
    onPick: (Color) -> Unit,
) {
    var current by remember { mutableStateOf(initial) }
    val hsv = remember(initial) {
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(initial.toArgb(), arr)
        arr
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    var alpha by remember { mutableFloatStateOf(initial.alpha) }

    fun rebuild() {
        val argb = android.graphics.Color.HSVToColor(
            (alpha * 255).toInt().coerceIn(0, 255),
            floatArrayOf(hue, sat, value)
        )
        current = Color(argb)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PALETTE.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { c ->
                            Surface(
                                shape = CircleShape,
                                color = c,
                                border = BorderStroke(
                                    if (current.toArgb() == c.toArgb()) 3.dp else 1.dp,
                                    if (current.toArgb() == c.toArgb()) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.size(30.dp).clickable {
                                    current = c
                                    val arr = FloatArray(3)
                                    android.graphics.Color.colorToHSV(c.toArgb(), arr)
                                    hue = arr[0]; sat = arr[1]; value = arr[2]; alpha = 1f
                                },
                            ) {}
                        }
                    }
                }
                Text("Hue"); Slider(value = hue, onValueChange = { hue = it; rebuild() }, valueRange = 0f..360f)
                Text("Saturation"); Slider(value = sat, onValueChange = { sat = it; rebuild() }, valueRange = 0f..1f)
                Text("Brightness"); Slider(value = value, onValueChange = { value = it; rebuild() }, valueRange = 0f..1f)
                Text("Opacity"); Slider(value = alpha, onValueChange = { alpha = it; rebuild() }, valueRange = 0.05f..1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Preview")
                    Spacer(Modifier.width(12.dp))
                    Surface(
                        shape = CircleShape, color = current,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(36.dp),
                    ) {}
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(current); onDismiss() }) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- Slider dialog

@Composable
fun SliderDialog(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var v by remember { mutableFloatStateOf(value) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("${v.toInt()} pt", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = v, onValueChange = { v = it; onChange(it) }, valueRange = range)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

// ---------------------------------------------------------------- Adjustments

private data class AdjustmentParam(
    val label: String,
    val range: ClosedFloatingPointRange<Float>,
    val default: Float,
    /** Named steps (e.g. gradient presets): the slider snaps and shows the name. */
    val options: List<String> = emptyList(),
    val unit: String = "",
)

private data class AdjustmentSpec(
    val name: String,
    val params: List<AdjustmentParam>,
    val apply: (android.graphics.Bitmap, List<Float>) -> android.graphics.Bitmap,
)

private val ADJUSTMENTS = listOf(
    AdjustmentSpec(
        "Opacity",
        listOf(AdjustmentParam("Opacity", 0f..1f, 0.6f)),
    ) { b, p -> Adjustments.opacity(b, p[0]) },
    AdjustmentSpec(
        "Hue / Saturation / Brightness",
        listOf(
            AdjustmentParam("Hue", -180f..180f, 0f),
            AdjustmentParam("Saturation", 0f..2f, 1f),
            AdjustmentParam("Brightness", -0.5f..0.5f, 0f),
        )
    ) { b, p -> Adjustments.hueSaturationBrightness(b, p[0], p[1], p[2]) },
    AdjustmentSpec(
        "Colour Balance",
        listOf(
            AdjustmentParam("Warmth", 3000f..10000f, 6500f),
            AdjustmentParam("Tint", -100f..100f, 0f),
        )
    ) { b, p -> Adjustments.colorBalance(b, p[0], p[1]) },
    AdjustmentSpec(
        "Curves",
        listOf(
            AdjustmentParam("Shadows", -0.25f..0.25f, 0f),
            AdjustmentParam("Midtones", -0.25f..0.25f, 0f),
            AdjustmentParam("Highlights", -0.25f..0.25f, 0f),
        )
    ) { b, p -> Adjustments.curves(b, p[0], p[1], p[2]) },
    AdjustmentSpec(
        "Gradient Map",
        listOf(
            AdjustmentParam(
                "Palette", 0f..(Adjustments.GRADIENT_PRESETS.size - 1).toFloat(), 0f,
                options = Adjustments.GRADIENT_PRESETS.map { it.first },
            ),
            AdjustmentParam("Intensity", 0f..1f, 0.8f),
        )
    ) { b, p -> Adjustments.gradientMap(b, p[0].roundToInt(), p[1]) },
    AdjustmentSpec(
        "Gaussian Blur",
        listOf(AdjustmentParam("Radius", 0f..40f, 8f, unit = " px"))
    ) { b, p -> Adjustments.blur(b, p[0]) },
    AdjustmentSpec(
        "Perspective Blur",
        listOf(
            AdjustmentParam("Amount", 0f..60f, 20f, unit = " px"),
            AdjustmentParam("Centre X", 0f..100f, 50f, unit = "%"),
            AdjustmentParam("Centre Y", 0f..100f, 50f, unit = "%"),
        )
    ) { b, p -> Adjustments.perspectiveBlur(b, p[0], p[1], p[2]) },
    AdjustmentSpec(
        "Noise",
        listOf(AdjustmentParam("Amount", 0f..1f, 0.25f))
    ) { b, p -> Adjustments.noise(b, p[0]) },
    AdjustmentSpec(
        "Sharpen",
        listOf(AdjustmentParam("Amount", 0f..2f, 0.7f))
    ) { b, p -> Adjustments.sharpen(b, p[0]) },
    AdjustmentSpec(
        "Chromatic Aberration",
        listOf(AdjustmentParam("Offset", 0f..24f, 6f, unit = " px"))
    ) { b, p -> Adjustments.chromaticAberration(b, p[0]) },
    AdjustmentSpec(
        "Glitch",
        listOf(
            AdjustmentParam("Amount", 0f..1f, 0.5f),
            AdjustmentParam("Bands", 4f..40f, 14f),
            AdjustmentParam("Variation", 1f..50f, 7f),
        )
    ) { b, p -> Adjustments.glitch(b, p[0], p[1].roundToInt(), p[2].roundToInt().toLong()) },
    AdjustmentSpec(
        "Liquify",
        listOf(
            AdjustmentParam("Twirl", -360f..360f, 90f, unit = "\u00B0"),
            AdjustmentParam("Pinch / Expand", -1f..1f, 0f),
            AdjustmentParam("Radius", 5f..100f, 40f, unit = "%"),
            AdjustmentParam("Centre X", 0f..100f, 50f, unit = "%"),
            AdjustmentParam("Centre Y", 0f..100f, 50f, unit = "%"),
        )
    ) { b, p -> Adjustments.liquify(b, p[0], p[1], p[2], p[3], p[4]) },
    AdjustmentSpec(
        "Mosaic",
        listOf(AdjustmentParam("Cell Size", 4f..30f, 16f))
    ) { b, p -> Adjustments.pixellate(b, p[0].toInt()) },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdjustmentsSheet(vm: EditorViewModel, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf<AdjustmentSpec?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        val spec = selected
        if (spec == null) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                Text("Adjustments", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "Applied to the active layer.", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                ADJUSTMENTS.forEach { a ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selected = a }
                            .padding(vertical = 12.dp),
                    ) { Text(a.name) }
                    HorizontalDivider()
                }
                }
            }
        } else {
            val values = remember(spec) {
                spec.params.map { mutableFloatStateOf(it.default) }
            }
            Column(
                Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(spec.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                spec.params.forEachIndexed { i, param ->
                    val range = param.range
                    Row(Modifier.fillMaxWidth()) {
                        Text(param.label)
                        Spacer(Modifier.weight(1f))
                        val v = values[i].floatValue
                        Text(
                            when {
                                param.options.isNotEmpty() ->
                                    param.options[v.roundToInt().coerceIn(0, param.options.size - 1)]
                                range.endInclusive - range.start <= 4f -> String.format("%.2f", v)
                                else -> v.roundToInt().toString() + param.unit
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Slider(
                        value = values[i].floatValue,
                        onValueChange = {
                            values[i].floatValue = if (param.options.isNotEmpty()) it.roundToInt().toFloat() else it
                        },
                        valueRange = range,
                        steps = if (param.options.size > 2) param.options.size - 2 else 0,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { selected = null }) { Text("Back") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = {
                        val params = values.map { it.floatValue }
                        vm.applyAdjustment(spec.name) { bmp -> spec.apply(bmp, params) }
                        onDismiss()
                    }) { Text("Apply") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Layers panel

@Composable
fun LayersPanel(
    vm: EditorViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier.width(280.dp).fillMaxHeight(),
    shape: Shape = RectangleShape,
) {
    var renaming by remember { mutableStateOf(-1) }
    var renameText by remember { mutableStateOf("") }
    var optionsFor by remember { mutableStateOf<String?>(null) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier,
        shape = shape,
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Layers", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.duplicateActiveLayer() }) {
                    Icon(Icons.Filled.ContentCopy, "Duplicate layer", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { vm.addLayer() }) {
                    Icon(Icons.Filled.Add, "Add layer")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, "Close")
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))

            val layers = vm.page.layers
            // Top of the stack first (like iOS/Procreate).
            LazyColumn {
                itemsIndexed(layers.asReversed()) { revIndex, layer ->
                    val index = layers.size - 1 - revIndex
                    val active = index == vm.page.activeLayerIndex
                    val clipped = layer.isClipped && index > 0
                    var menu by remember(layer.id) { mutableStateOf(false) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                else Color.Transparent
                            )
                            .clickable { vm.setActiveLayer(index) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (clipped) {
                            // Clipping indicator: the row hooks onto the layer below.
                            Text(
                                "\u21B3", fontSize = 14.sp, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(14.dp)
                                    .semantics { contentDescription = "Clipped to layer below" },
                            )
                        }
                        IconButton(
                            onClick = { vm.setLayerVisible(index, !layer.isVisible) },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                if (layer.isVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                "Visibility", modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        // Thumbnail
                        val bmp = remember(layer, vm.bitmapVersion) {
                            runCatching {
                                // On the paper colour, so light content (stars, white ink) stays visible.
                                com.sketchbook.app.drawing.LayerCompositor.layerThumbnail(
                                    vm.layerBitmap(layer), vm.document.backgroundHex, maxEdge = 132,
                                )
                            }.getOrNull()
                        }
                        Box(
                            Modifier
                                .size(width = 44.dp, height = 34.dp)
                                .background(Color.White, RoundedCornerShape(4.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                        ) {
                            bmp?.let {
                                Image(
                                    it.asImageBitmap(), null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(1.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(layer.name, fontSize = 13.sp, maxLines = 1)
                            if (layer.opacity < 1f || layer.blendMode != LayerBlendMode.NORMAL) Text(
                                buildString {
                                    append(layer.blendMode.title)
                                    if (layer.opacity < 1f) append(" \u00B7 ${(layer.opacity * 100).roundToInt()}%")
                                },
                                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                        // Blend badge: opens Layer Options.
                        Surface(
                            onClick = { vm.setActiveLayer(index); optionsFor = layer.id },
                            shape = RoundedCornerShape(6.dp),
                            color = if (layer.blendMode == LayerBlendMode.NORMAL)
                                MaterialTheme.colorScheme.surfaceVariant
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            modifier = Modifier.padding(horizontal = 2.dp).size(width = 30.dp, height = 24.dp)
                                .semantics { contentDescription = "Layer options, blend ${layer.blendMode.title}" },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(layer.blendMode.badge, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (layer.isLocked) Icon(
                            Icons.Filled.Lock, null, modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box {
                            IconButton(onClick = { menu = true }, modifier = Modifier.size(30.dp)) {
                                Text("⋯")
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Rename…") }, onClick = {
                                    menu = false; renaming = index; renameText = layer.name
                                })
                                DropdownMenuItem(
                                    text = { Text(if (layer.isLocked) "Unlock" else "Lock") },
                                    leadingIcon = {
                                        Icon(if (layer.isLocked) Icons.Filled.LockOpen else Icons.Filled.Lock, null)
                                    },
                                    onClick = { menu = false; vm.setLayerLocked(index, !layer.isLocked) })
                                DropdownMenuItem(
                                    text = { Text("Layer Options\u2026") },
                                    leadingIcon = { Icon(Icons.Filled.Tune, null) },
                                    onClick = { menu = false; vm.setActiveLayer(index); optionsFor = layer.id })
                                if (index > 0) DropdownMenuItem(
                                    text = { Text(if (layer.isClipped) "Release Clipping Mask" else "Clipping Mask") },
                                    onClick = { menu = false; vm.toggleClipping(index) })
                                if (index > 0) DropdownMenuItem(
                                    text = { Text("Merge Down") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallMerge, null) },
                                    enabled = !layers[index - 1].isLocked,
                                    onClick = { menu = false; vm.mergeDown(index) })
                                DropdownMenuItem(
                                    text = { Text("Clear Layer") },
                                    leadingIcon = { Icon(Icons.Filled.LayersClear, null) },
                                    enabled = !layer.isLocked,
                                    onClick = { menu = false; vm.clearLayer(index) })
                                DropdownMenuItem(
                                    text = { Text("Move Up") },
                                    leadingIcon = { Icon(Icons.Filled.ArrowUpward, null) },
                                    onClick = { menu = false; vm.moveLayer(index, (index + 1).coerceAtMost(layers.size - 1)) })
                                DropdownMenuItem(
                                    text = { Text("Move Down") },
                                    leadingIcon = { Icon(Icons.Filled.ArrowDownward, null) },
                                    onClick = { menu = false; vm.moveLayer(index, (index - 1).coerceAtLeast(0)) })
                                DropdownMenuItem(
                                    text = { Text("Delete Layer", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { menu = false; vm.deleteLayer(index) })
                            }
                        }
                    }
                }
            }
        }
    }

    optionsFor?.let { id ->
        val idx = vm.page.layers.indexOfFirst { it.id == id }
        if (idx < 0) optionsFor = null
        else LayerOptionsSheet(vm, idx) { optionsFor = null }
    }

    if (renaming >= 0) {
        AlertDialog(
            onDismissRequest = { renaming = -1 },
            title = { Text("Rename Layer") },
            text = {
                OutlinedTextField(renameText, { renameText = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.renameLayer(renaming, renameText); renaming = -1
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = -1 }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------- Pages sidebar

@Composable
fun PagesSidebar(vm: EditorViewModel, onCollapse: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.width(168.dp).fillMaxHeight(),
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pages", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.addPage(after = true) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.Add, "Add page", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCollapse, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.Close, "Collapse", modifier = Modifier.size(16.dp))
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(vm.document.pages) { index, page ->
                    val current = index == vm.document.currentPageIndex
                    val aspect = vm.document.canvasWidth / vm.document.canvasHeight
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height((140 / aspect).coerceIn(60f, 190f).dp)
                                .background(Color.White, RoundedCornerShape(6.dp))
                                .border(
                                    if (current) 3.dp else 1.dp,
                                    if (current) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable { vm.goToPage(index) },
                        ) {
                            // Lightweight preview: render at small scale (only for non-current pages occasionally)
                            if (vm.document.pages.size > 1) {
                                IconButton(
                                    onClick = { vm.goToPage(index); vm.deleteCurrentPage() },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(24.dp)
                                        .background(Color.Black.copy(alpha = 0.3f), CircleShape),
                                ) {
                                    Icon(
                                        Icons.Filled.Delete, "Delete page",
                                        tint = Color.White, modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Text("${index + 1}", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Shape editing overlay

@Composable
fun ShapeEditingOverlay(
    vm: EditorViewModel,
    pending: PendingShape,
    totalScale: Float,
    canvasOrigin: Offset,
) {
    val density = LocalDensity.current

    // Screen-space rect of the pending shape.
    val left = canvasOrigin.x + pending.rect.left * totalScale
    val top = canvasOrigin.y + pending.rect.top * totalScale
    val width = pending.rect.width() * totalScale
    val height = pending.rect.height() * totalScale

    // Selection box (move by drag)
    Box(
        Modifier
            .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .size(
                with(density) { width.toDp() },
                with(density) { height.toDp() }
            )
            .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
            .pointerInput(pending.kind) {
                detectDragGestures { change, drag ->
                    change.consume()
                    val d = drag / totalScale
                    val r = RectF(vm.pendingShape?.rect ?: return@detectDragGestures)
                    r.offset(d.x, d.y)
                    vm.pendingShape = vm.pendingShape?.copy(rect = r)
                }
            }
    )

    // Resize handle (bottom-right corner)
    Box(
        Modifier
            .offset {
                IntOffset(
                    (left + width - 14).roundToInt(),
                    (top + height - 14).roundToInt()
                )
            }
            .size(28.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .pointerInput(pending.kind) {
                detectDragGestures { change, drag ->
                    change.consume()
                    val d = drag / totalScale
                    val r = RectF(vm.pendingShape?.rect ?: return@detectDragGestures)
                    r.right = (r.right + d.x).coerceAtLeast(r.left + 8)
                    r.bottom = (r.bottom + d.y).coerceAtLeast(r.top + 8)
                    vm.pendingShape = vm.pendingShape?.copy(rect = r)
                }
            }
    )

    // Action bar
    Surface(
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 4.dp,
        modifier = Modifier.offset {
            IntOffset(left.roundToInt(), (top - 56).coerceAtLeast(4f).roundToInt())
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                vm.pendingShape = vm.pendingShape?.copy(flipH = !(vm.pendingShape?.flipH ?: false))
            }) { Icon(Icons.Filled.Flip, "Flip horizontal") }
            IconButton(onClick = {
                vm.pendingShape = vm.pendingShape?.copy(flipV = !(vm.pendingShape?.flipV ?: false))
            }) {
                Icon(Icons.Filled.Flip, "Flip vertical",
                    modifier = Modifier.graphicsLayer(rotationZ = 90f))
            }
            // Rotation nudge buttons (15° steps)
            TextButton(onClick = {
                vm.pendingShape = vm.pendingShape?.copy(rotation = (vm.pendingShape?.rotation ?: 0f) - 15f)
            }) { Text("⟲") }
            TextButton(onClick = {
                vm.pendingShape = vm.pendingShape?.copy(rotation = (vm.pendingShape?.rotation ?: 0f) + 15f)
            }) { Text("⟳") }
            IconButton(onClick = { vm.cancelPendingShape() }) {
                Icon(Icons.Filled.Close, "Cancel", tint = MaterialTheme.colorScheme.error)
            }
            IconButton(onClick = { vm.commitPendingShape() }) {
                Icon(Icons.Filled.Check, "Commit", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

