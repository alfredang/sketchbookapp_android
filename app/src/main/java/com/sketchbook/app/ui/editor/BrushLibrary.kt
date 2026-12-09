package com.sketchbook.app.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Grass
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Interests
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.ModeEdit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sketchbook.app.drawing.BrushRenderer
import com.sketchbook.app.model.BrushType
import com.sketchbook.app.drawing.ColorMath
import com.sketchbook.app.model.PencilGrade
import com.sketchbook.app.model.Stroke
import com.sketchbook.app.model.StrokePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

// ---------------------------------------------------------------- Brush library

private fun categoryIcon(c: BrushType.Category): ImageVector = when (c) {
    BrushType.Category.SPARKLES -> Icons.Filled.AutoAwesome
    BrushType.Category.SKETCHING -> Icons.Filled.ModeEdit
    BrushType.Category.INKING -> Icons.Filled.BorderColor
    BrushType.Category.DRAWING -> Icons.Filled.Draw
    BrushType.Category.PAINTING -> Icons.Filled.Brush
    BrushType.Category.ARTISTIC -> Icons.Filled.Palette
    BrushType.Category.CALLIGRAPHY -> Icons.Filled.Gesture
    BrushType.Category.AIRBRUSHING -> Icons.Filled.Air
    BrushType.Category.SPRAY_PAINTS -> Icons.Filled.BubbleChart
    BrushType.Category.TEXTURES -> Icons.Filled.Texture
    BrushType.Category.ABSTRACT -> Icons.Filled.Interests
    BrushType.Category.CHARCOALS -> Icons.Filled.Grain
    BrushType.Category.ELEMENTS -> Icons.Filled.AcUnit
    BrushType.Category.LUMINANCE -> Icons.Filled.Lightbulb
    BrushType.Category.INDUSTRIAL -> Icons.Filled.Construction
    BrushType.Category.ORGANIC -> Icons.Filled.Grass
    BrushType.Category.WATER -> Icons.Filled.WaterDrop
    BrushType.Category.RETRO -> Icons.Filled.Gamepad
    BrushType.Category.VINTAGE -> Icons.Filled.FilterVintage
    BrushType.Category.TOUCHUPS -> Icons.Filled.Healing
}

/** Rendered stroke previews, cached for the process (keyed by brush id + ink colour). */
private object BrushPreviewCache {
    const val W = 360
    const val H = 110
    private val cache = HashMap<String, Bitmap>()

    /** [width] overrides the brush's preview width (pencil grades). */
    @Synchronized
    fun get(brush: BrushType, argb: Int, width: Float? = null): Bitmap {
        val key = "${brush.id}#$argb#$width"
        cache[key]?.let { return it }
        val bmp = render(brush, argb, width)
        cache[key] = bmp
        return bmp
    }

    private fun render(brush: BrushType, argb: Int, widthOverride: Float?): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val n = 48
        val left = 22f
        val right = W - 22f
        val mid = H / 2f
        val amp = H * (if (brush.isStamp) 0.1f else 0.2f)
        // A gentle S-squiggle with a pressure swell in the middle.
        val pts = (0..n).map { i ->
            val t = i / n.toFloat()
            // Uneven sample spacing = changing speed, so Speed -> Size shows too.
            val u = t + 0.06f * sin(t * 2 * PI).toFloat()
            StrokePoint(
                left + (right - left) * u,
                mid + amp * sin(t * 2 * PI).toFloat(),
                (0.35f + 0.65f * sin(t * PI).toFloat()).coerceIn(0.2f, 1f),
            )
        }
        // Each brush at its own size range (mid slider), so a Technical Pen
        // previews as a hairline and a Brush Pen as a bold swell.
        val width = widthOverride ?: if (brush.isStamp) 20f else brush.mapSize(28f).coerceIn(1.8f, 16f)
        val stroke = Stroke(
            brush = brush,
            colorHex = String.format("#%08X", argb),
            width = width,
            points = pts,
            seed = brush.id.hashCode().toLong(),
        )
        runCatching { BrushRenderer.drawStroke(canvas, stroke) }
        return bmp
    }
}

private const val PREVIEW_INK = 0xFF1C1F26.toInt()
private const val PREVIEW_SPARKLE_INK = 0xFF3D5AFE.toInt()

/**
 * Two-column brush library: categories on the left, the category's brushes with
 * live stroke previews on the right. Size and opacity sit on top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrushLibrarySheet(vm: EditorViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var category by remember { mutableStateOf(vm.brush.category) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Brush Library", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.weight(1f))
                Text(vm.brush.title, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", fontSize = 12.sp, modifier = Modifier.width(56.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = vm.brushSize, onValueChange = { vm.brushSize = it },
                    valueRange = BrushType.MIN_SIZE..BrushType.MAX_SIZE, modifier = Modifier.weight(1f),
                )
                Text("${vm.brushSize.toInt()} pt", fontSize = 12.sp, modifier = Modifier.width(44.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Opacity", fontSize = 12.sp, modifier = Modifier.width(56.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = vm.brushOpacity, onValueChange = { vm.brushOpacity = it },
                    valueRange = 0.05f..1f, modifier = Modifier.weight(1f),
                )
                Text("${(vm.brushOpacity * 100).toInt()}%", fontSize = 12.sp, modifier = Modifier.width(44.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))

            Row(Modifier.fillMaxWidth().height(460.dp)) {
                // Categories
                LazyColumn(Modifier.width(124.dp).fillMaxHeight()) {
                    items(BrushType.Category.entries) { c ->
                        val selected = c == category
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else Color.Transparent
                                )
                                .clickable { category = c }
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                categoryIcon(c), null, modifier = Modifier.size(18.dp),
                                tint = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                c.title, fontSize = 13.sp, maxLines = 1,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
                VerticalDivider(Modifier.padding(horizontal = 6.dp))
                // Brushes in the category
                val brushes = remember(category) { BrushType.brushes(category) }
                val listState = rememberLazyListState()
                LaunchedEffect(category) { listState.scrollToItem(0) }
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight(),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(brushes, key = { it.id }) { b ->
                        BrushRow(
                            brush = b,
                            selected = vm.brush == b,
                            onClick = { vm.brush = b; vm.toolMode = ToolMode.DRAW },
                        )
                    }
                    if (category == BrushType.Category.SKETCHING) {
                        item {
                            Text(
                                "PENCIL GRADES", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                            )
                        }
                        items(PencilGrade.entries) { g ->
                            val selected = vm.brush == BrushType.PENCIL && vm.pencilGrade == g
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else Color.Transparent
                                    )
                                    .clickable { vm.selectPencilGrade(g) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Pencil ${g.title}", modifier = Modifier.width(76.dp), fontSize = 14.sp)
                                val gradeArgb = ColorMath.parseHex(g.hex)
                                val preview = remember(g) {
                                    BrushPreviewCache.get(BrushType.PENCIL, gradeArgb, g.pointWidth * 1.6f).asImageBitmap()
                                }
                                Image(
                                    preview, contentDescription = "Pencil ${g.title} preview",
                                    modifier = Modifier.weight(1f).height(34.dp)
                                        .clip(RoundedCornerShape(6.dp)).background(Color(0xFFF7F7F7)),
                                    contentScale = ContentScale.Fit,
                                )
                                if (selected) Icon(Icons.Filled.Check, null,
                                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrushRow(brush: BrushType, selected: Boolean, onClick: () -> Unit) {
    val ink = if (brush.category == BrushType.Category.SPARKLES || brush.category == BrushType.Category.LUMINANCE)
        PREVIEW_SPARKLE_INK else PREVIEW_INK
    val preview by produceState<Bitmap?>(initialValue = null, brush.id) {
        value = withContext(Dispatchers.Default) { BrushPreviewCache.get(brush, ink) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else Color(0x1F000000),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = "${brush.title} brush" }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(brush.title, fontSize = 13.sp, color = Color(0xFF1C1F26),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Filled.Check, null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        }
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            preview?.let {
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(48.dp))
            }
        }
    }
}
