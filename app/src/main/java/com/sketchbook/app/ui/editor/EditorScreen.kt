package com.sketchbook.app.ui.editor

import android.graphics.Paint
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sketchbook.app.data.AppSettings
import com.sketchbook.app.data.DocumentStore
import com.sketchbook.app.drawing.BlendModes
import com.sketchbook.app.drawing.BrushRenderer
import com.sketchbook.app.drawing.LayerCompositor
import com.sketchbook.app.drawing.TemplateRenderer
import com.sketchbook.app.model.SketchDocument
import com.sketchbook.app.model.SymmetryMode
import com.sketchbook.app.model.TemplateKind
import com.sketchbook.app.ui.theme.BrandSecondary
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun EditorScreen(
    initialDocument: SketchDocument,
    store: DocumentStore,
    settings: AppSettings,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val vm = remember { EditorViewModel(initialDocument, store, settings, scope) }
    DisposableEffect(Unit) { onDispose { vm.dispose() } }
    val density = LocalDensity.current.density

    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    // Zoom: 1 = fit; user zoom 1..5 on top of the fit scale.
    var zoom by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val fitScale = remember(viewSize, vm.document.canvasWidth, vm.document.canvasHeight) {
        if (viewSize == IntSize.Zero) 1f
        else min(
            (viewSize.width - 32f) / vm.document.canvasWidth,
            (viewSize.height - 32f) / vm.document.canvasHeight,
        ).coerceAtLeast(0.01f)
    }
    val totalScale = fitScale * zoom
    // Particle brushes are sized in screen terms (see EditorViewModel.canvasPxPerDp).
    vm.canvasPxPerDp = density / totalScale

    fun canvasOrigin(): Offset {
        // Canvas top-left in view coordinates (centered at fit, then panned).
        val cw = vm.document.canvasWidth * totalScale
        val ch = vm.document.canvasHeight * totalScale
        return Offset(
            (viewSize.width - cw) / 2f + offset.x,
            (viewSize.height - ch) / 2f + offset.y,
        )
    }

    fun toCanvas(p: Offset): Offset {
        val o = canvasOrigin()
        return Offset((p.x - o.x) / totalScale, (p.y - o.y) / totalScale)
    }

    val closeAction: () -> Unit = { vm.saveAndClose(onClose) }
    BackHandler { closeAction() }

    var showBrushPicker by remember { mutableStateOf(false) }
    var showShapesPicker by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var showSizePopover by remember { mutableStateOf(false) }
    var showEraserPopover by remember { mutableStateOf(false) }
    var showAdjustments by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Tablets / landscape: docked layers panel; phones: floating over the canvas.
        val wide = maxWidth >= 720.dp
        val compactHeight = maxHeight < 560.dp
        Column(Modifier.fillMaxSize()) {
            StudioTopBar(
                vm = vm,
                onBack = closeAction,
                onOpenBrushPicker = { showBrushPicker = true },
                onOpenShapesPicker = { showShapesPicker = true },
                onOpenColorPicker = { showColorPicker = true },
                onOpenEraserPopover = { showEraserPopover = true },
                onOpenAdjustments = { showAdjustments = true },
                onToggleLayers = { showLayers = !showLayers },
                onFitCanvas = { zoom = 1f; offset = Offset.Zero },
                onSave = { scope.launch { vm.saveNow() } },
            )
            HorizontalDivider()

            Row(Modifier.fillMaxWidth().weight(1f)) {
                if (showPages) {
                    PagesSidebar(vm = vm, onCollapse = { showPages = false })
                }

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onSizeChanged { viewSize = it }
                ) {
                    DrawingCanvas(
                        vm = vm,
                        totalScale = totalScale,
                        canvasOriginProvider = ::canvasOrigin,
                        toCanvas = ::toCanvas,
                        onZoomPan = { zoomChange, panChange, centroid ->
                            val oldScale = fitScale * zoom
                            val newZoom = (zoom * zoomChange).coerceIn(1f, 5f)
                            val newScale = fitScale * newZoom
                            // Keep the centroid stable while zooming.
                            val o = canvasOrigin()
                            val canvasPt = Offset((centroid.x - o.x) / oldScale, (centroid.y - o.y) / oldScale)
                            zoom = newZoom
                            val cw = vm.document.canvasWidth * newScale
                            val ch = vm.document.canvasHeight * newScale
                            val baseX = (viewSize.width - cw) / 2f
                            val baseY = (viewSize.height - ch) / 2f
                            offset = Offset(
                                centroid.x - canvasPt.x * newScale - baseX + panChange.x,
                                centroid.y - canvasPt.y * newScale - baseY + panChange.y,
                            )
                            if (newZoom <= 1.001f) offset = Offset.Zero
                        },
                    )

                    vm.pendingShape?.let { ps ->
                        ShapeEditingOverlay(
                            vm = vm,
                            pending = ps,
                            totalScale = totalScale,
                            canvasOrigin = canvasOrigin(),
                        )
                    }

                    BrushSidebar(
                        vm = vm,
                        compact = compactHeight,
                        onSizeOptions = {
                            if (vm.toolMode == ToolMode.ERASE) showEraserPopover = true else showSizePopover = true
                        },
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                    )

                    PageControl(
                        vm = vm,
                        pagesShown = showPages,
                        onTogglePages = { showPages = !showPages },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                    )

                    if (vm.isBusy) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center).size(44.dp))
                    }

                    if (showLayers && !wide) {
                        LayersPanel(
                            vm = vm,
                            onClose = { showLayers = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .widthIn(max = 300.dp)
                                .fillMaxHeight()
                                .shadow(8.dp, RoundedCornerShape(14.dp)),
                            shape = RoundedCornerShape(14.dp),
                        )
                    }
                }

                if (showLayers && wide) {
                    LayersPanel(
                        vm = vm,
                        onClose = { showLayers = false },
                        modifier = Modifier.width(300.dp).fillMaxHeight(),
                    )
                }
            }
        }
    }

    if (showBrushPicker) BrushLibrarySheet(vm) { showBrushPicker = false }
    if (showShapesPicker) ShapesPickerSheet(vm) { showShapesPicker = false }
    if (showColorPicker) ColorPickerDialog(
        initial = vm.color,
        onDismiss = { showColorPicker = false },
        onPick = { vm.color = it },
    )
    if (showSizePopover) SliderDialog(
        title = "Brush Size",
        value = vm.brushSize, range = 1f..60f,
        onChange = { vm.brushSize = it },
        onDismiss = { showSizePopover = false },
    )
    if (showEraserPopover) SliderDialog(
        title = "Eraser Size",
        value = vm.eraseWidth, range = 4f..120f,
        onChange = { vm.eraseWidth = it },
        onDismiss = { showEraserPopover = false },
    )
    if (showAdjustments) AdjustmentsSheet(vm) { showAdjustments = false }
}

// ---------------------------------------------------------------- Canvas

@Composable
private fun DrawingCanvas(
    vm: EditorViewModel,
    totalScale: Float,
    canvasOriginProvider: () -> Offset,
    toCanvas: (Offset) -> Offset,
    onZoomPan: (Float, Offset, Offset) -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val bitmapVersion = vm.bitmapVersion // read to trigger redraws on stroke commits

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(vm.toolMode, vm.fingerDrawing) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    val isStylus = first.type == PointerType.Stylus
                    val canDraw = isStylus || vm.fingerDrawing
                    var strokeStarted = false
                    var strokeCancelled = false
                    var transforming = false
                    var transformed = false
                    var maxPointers = 1
                    val startPos = first.position
                    var moved = false

                    val drawingTool = vm.toolMode == ToolMode.DRAW || vm.toolMode == ToolMode.ERASE
                    if (canDraw && drawingTool && vm.pendingShape == null) {
                        val c = toCanvas(first.position)
                        vm.startLiveStroke(c.x, c.y, first.pressure)
                        strokeStarted = true
                    }

                    var shapeStart: Offset? = null
                    if (canDraw && vm.toolMode == ToolMode.SHAPE && vm.pendingShape == null) {
                        shapeStart = toCanvas(first.position)
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        maxPointers = max(maxPointers, pressed.size)

                        if (pressed.size >= 2) {
                            if (strokeStarted && !strokeCancelled) {
                                vm.cancelLiveStroke(); strokeCancelled = true
                            }
                            transforming = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid()
                            if (abs(zoomChange - 1f) > 0.004f || panChange.getDistance() > 1.5f) {
                                transformed = true
                            }
                            if (centroid != Offset.Unspecified) {
                                onZoomPan(zoomChange, panChange, centroid)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1 && !transforming) {
                            val change = pressed[0]
                            if (change.positionChanged()) {
                                if ((change.position - startPos).getDistance() > 6f) moved = true
                                if (strokeStarted && !strokeCancelled) {
                                    val c = toCanvas(change.position)
                                    vm.addLivePoint(c.x, c.y, change.pressure)
                                    change.consume()
                                } else if (shapeStart != null) {
                                    val c = toCanvas(change.position)
                                    val r = android.graphics.RectF(
                                        min(shapeStart.x, c.x), min(shapeStart.y, c.y),
                                        max(shapeStart.x, c.x), max(shapeStart.y, c.y),
                                    )
                                    if (r.width() > 4 && r.height() > 4) {
                                        vm.pendingShape = PendingShape(vm.shapeKind, r)
                                    }
                                    change.consume()
                                }
                            }
                        }
                        if (event.changes.none { it.pressed }) break
                    }

                    if (strokeStarted && !strokeCancelled) {
                        vm.endLiveStroke()
                    } else if (!strokeStarted && !transformed && transforming.not() && !moved) {
                        // Single-pointer tap
                        if (vm.toolMode == ToolMode.FILL && canDraw) {
                            val c = toCanvas(startPos)
                            if (c.x >= 0 && c.y >= 0 && c.x < vm.canvasW && c.y < vm.canvasH) {
                                vm.floodFill(c.x, c.y)
                            }
                        }
                    } else if (transforming && !transformed) {
                        // Multi-finger tap without movement: undo / redo shortcuts.
                        when (maxPointers) {
                            2 -> vm.undo()
                            3 -> vm.redo()
                        }
                    }
                }
            }
    ) {
        val origin = canvasOriginProvider()
        val doc = vm.document
        val w = doc.canvasWidth
        val h = doc.canvasHeight

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.translate(origin.x, origin.y)
            nc.scale(totalScale, totalScale)
            nc.clipRect(0f, 0f, w, h)

            // Paper + template
            nc.drawColor(BrushRenderer.parseColor(doc.backgroundHex))
            TemplateRenderer.draw(nc, doc.template, w, h)

            // Layers (bottom -> top) with opacity, blend mode and clipping masks.
            val page = vm.page
            val layers = page.layers
            val rect = Rect(0, 0, w.toInt(), h.toInt())
            val plain = Paint(Paint.FILTER_BITMAP_FLAG)
            layers.forEachIndexed { index, layer ->
                if (!layer.isVisible) return@forEachIndexed
                val base = LayerCompositor.clipBase(layers, index)
                if (base != null && !layers[base].isVisible) return@forEachIndexed
                val live = if (index == page.activeLayerIndex) vm.liveStroke else null
                val bmp = vm.layerBitmap(layer)
                if (base == null && live == null) {
                    nc.drawBitmap(bmp, null, rect, BlendModes.layerPaint(layer))
                    return@forEachIndexed
                }
                // Offscreen layer: the live stroke (and a real eraser preview) and the
                // clipping mask are applied before the layer's opacity and blend mode.
                nc.saveLayer(0f, 0f, w, h, BlendModes.layerPaint(layer))
                nc.drawBitmap(bmp, null, rect, plain)
                if (live != null) {
                    BrushRenderer.drawStroke(nc, live)
                    vm.mirroredStrokes(live).forEach { BrushRenderer.drawStroke(nc, it) }
                }
                if (base != null) nc.drawBitmap(vm.layerBitmap(layers[base]), null, rect, BlendModes.maskPaint())
                nc.restore()
            }

            // Symmetry guides
            if (vm.symmetry != SymmetryMode.OFF) {
                val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f / totalScale
                    color = android.graphics.Color.argb(
                        178,
                        (BrandSecondary.red * 255).toInt(),
                        (BrandSecondary.green * 255).toInt(),
                        (BrandSecondary.blue * 255).toInt(),
                    )
                    pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 10f), 0f)
                }
                if (vm.symmetry == SymmetryMode.VERTICAL || vm.symmetry == SymmetryMode.QUAD) {
                    nc.drawLine(w / 2f, 0f, w / 2f, h, guide)
                }
                if (vm.symmetry == SymmetryMode.HORIZONTAL || vm.symmetry == SymmetryMode.QUAD) {
                    nc.drawLine(0f, h / 2f, w, h / 2f, guide)
                }
            }

            nc.restore()
        }
    }
}

// ---------------------------------------------------------------- Top bar

/**
 * Studio arrangement: Gallery + actions / adjustments / transform / grid on the
 * LEFT, painting tools + layers + colour on the RIGHT. When one row does not fit
 * (phones in portrait) it splits into two rows. Size, opacity and undo/redo
 * live in the left-edge sidebar on the canvas.
 */
@Composable
private fun StudioTopBar(
    vm: EditorViewModel,
    onBack: () -> Unit,
    onOpenBrushPicker: () -> Unit,
    onOpenShapesPicker: () -> Unit,
    onOpenColorPicker: () -> Unit,
    onOpenEraserPopover: () -> Unit,
    onOpenAdjustments: () -> Unit,
    onToggleLayers: () -> Unit,
    onFitCanvas: () -> Unit,
    onSave: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        val oneRow = maxWidth >= 660.dp
        if (oneRow) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackToGallery(showLabel = true, onClick = onBack)
                VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp))
                LeadingTools(vm, onOpenAdjustments, onFitCanvas, onSave)
                Spacer(Modifier.weight(1f))
                TrailingTools(vm, onOpenBrushPicker, onOpenShapesPicker, onOpenColorPicker,
                    onOpenEraserPopover, onToggleLayers)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
                    BackToGallery(showLabel = false, onClick = onBack)
                    VerticalDivider(Modifier.height(26.dp).padding(horizontal = 2.dp))
                    LeadingTools(vm, onOpenAdjustments, onFitCanvas, onSave)
                }
                Row(
                    Modifier.fillMaxWidth().height(50.dp).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Spacer(Modifier.weight(1f, fill = false))
                    TrailingTools(vm, onOpenBrushPicker, onOpenShapesPicker, onOpenColorPicker,
                        onOpenEraserPopover, onToggleLayers)
                }
            }
        }
    }
}

@Composable
private fun BackToGallery(showLabel: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = Color.Transparent,
        modifier = Modifier.height(44.dp).semantics { contentDescription = "Back to Gallery" },
    ) {
        Row(
            Modifier.padding(horizontal = 6.dp).fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.ChevronLeft, contentDescription = null)
            if (showLabel) Text("Gallery", fontWeight = FontWeight.Medium)
        }
    }
}

/** Left cluster: actions, adjustments, transform, grid / templates. */
@Composable
private fun LeadingTools(
    vm: EditorViewModel,
    onOpenAdjustments: () -> Unit,
    onFitCanvas: () -> Unit,
    onSave: () -> Unit,
) {
    var actionsMenu by remember { mutableStateOf(false) }
    var templateMenu by remember { mutableStateOf(false) }
    var transformMenu by remember { mutableStateOf(false) }

    Box {
        ToolButton(icon = Icons.Filled.MoreHoriz, label = "Actions", active = false) { actionsMenu = true }
        DropdownMenu(expanded = actionsMenu, onDismissRequest = { actionsMenu = false }) {
            DropdownMenuItem(text = { Text("Save Now") }, onClick = { actionsMenu = false; onSave() })
            HorizontalDivider()
            MenuHeader("Symmetry")
            SymmetryMode.entries.forEach { m ->
                DropdownMenuItem(
                    text = { Text(if (m == vm.symmetry) "✓ ${m.title}" else m.title) },
                    onClick = { actionsMenu = false; vm.symmetry = m })
            }
            HorizontalDivider()
            MenuHeader("Filter Effect")
            FilterMenuItems(vm) { actionsMenu = false }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Clear Current Page") },
                onClick = { actionsMenu = false; vm.clearCurrentPage() })
        }
    }
    ToolButton(icon = Icons.Filled.AutoFixHigh, label = "Adjustments", active = false, onClick = onOpenAdjustments)
    Box {
        ToolButton(icon = Icons.Filled.Transform, label = "Transform", active = false) { transformMenu = true }
        DropdownMenu(expanded = transformMenu, onDismissRequest = { transformMenu = false }) {
            DropdownMenuItem(text = { Text("Flip Horizontal") },
                onClick = { transformMenu = false; vm.flipActiveLayer(true) })
            DropdownMenuItem(text = { Text("Flip Vertical") },
                onClick = { transformMenu = false; vm.flipActiveLayer(false) })
            DropdownMenuItem(text = { Text("Fit to Canvas") },
                onClick = { transformMenu = false; onFitCanvas() })
        }
    }
    Box {
        ToolButton(icon = Icons.Filled.GridOn, label = "Grid", active = false) { templateMenu = true }
        DropdownMenu(expanded = templateMenu, onDismissRequest = { templateMenu = false }) {
            TemplateKind.entries.forEach { tk ->
                DropdownMenuItem(
                    text = { Text(if (tk == vm.document.template) "✓ ${tk.title}" else tk.title) },
                    onClick = { templateMenu = false; vm.setTemplate(tk) })
            }
        }
    }
}

/** Right cluster: brush, eraser, shapes, fill, finger toggle, layers, colour. */
@Composable
private fun TrailingTools(
    vm: EditorViewModel,
    onOpenBrushPicker: () -> Unit,
    onOpenShapesPicker: () -> Unit,
    onOpenColorPicker: () -> Unit,
    onOpenEraserPopover: () -> Unit,
    onToggleLayers: () -> Unit,
) {
    // Tap-again pattern: the first tap selects the tool, the second opens its options.
    ToolButton(icon = Icons.Filled.Brush, label = "Brushes", active = vm.toolMode == ToolMode.DRAW) {
        if (vm.toolMode == ToolMode.DRAW) onOpenBrushPicker() else vm.toolMode = ToolMode.DRAW
    }
    ToolButton(icon = EraserIcon, label = "Eraser", active = vm.toolMode == ToolMode.ERASE) {
        if (vm.toolMode == ToolMode.ERASE) onOpenEraserPopover() else vm.toolMode = ToolMode.ERASE
    }
    ToolButton(icon = Icons.Filled.Category, label = "Shapes", active = vm.toolMode == ToolMode.SHAPE) {
        if (vm.toolMode == ToolMode.SHAPE) onOpenShapesPicker() else vm.toolMode = ToolMode.SHAPE
    }
    ToolButton(icon = Icons.Filled.FormatColorFill, label = "Fill", active = vm.toolMode == ToolMode.FILL) {
        if (vm.toolMode == ToolMode.FILL) onOpenColorPicker() else vm.toolMode = ToolMode.FILL
    }
    ToolButton(
        icon = if (vm.fingerDrawing) Icons.Filled.TouchApp else Icons.Filled.PanTool,
        label = if (vm.fingerDrawing) "Finger drawing on" else "Finger drawing off",
        active = vm.fingerDrawing,
    ) { vm.fingerDrawing = !vm.fingerDrawing }
    ToolButton(icon = Icons.Filled.Layers, label = "Layers", active = false, onClick = onToggleLayers)
    // Colour well
    Surface(
        onClick = onOpenColorPicker,
        shape = CircleShape,
        color = Color.Transparent,
        modifier = Modifier.size(44.dp).semantics { contentDescription = "Colour" },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = CircleShape,
                color = vm.color,
                border = BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(30.dp),
            ) {}
        }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

@Composable
private fun FilterMenuItems(vm: EditorViewModel, dismiss: () -> Unit) {
    val a = com.sketchbook.app.drawing.Adjustments
    listOf<Pair<String, (android.graphics.Bitmap) -> android.graphics.Bitmap>>(
        "Mono" to { a.mono(it) },
        "Sepia" to { a.sepia(it) },
        "Vibrant" to { a.vibrant(it) },
        "Invert" to { a.invert(it) },
        "Soft Blur" to { a.blur(it, 6f) },
        "Mosaic" to { a.pixellate(it, 16) },
    ).forEach { (name, fn) ->
        DropdownMenuItem(text = { Text(name) }, onClick = { dismiss(); vm.applyAdjustment(name, fn) })
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = Modifier.padding(horizontal = 1.dp).size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon, contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// ---------------------------------------------------------------- Left sidebar

/**
 * Floating left-edge sidebar: brush size on top, a modify square (precise size),
 * opacity below, then undo / redo. Size follows the eraser when it is active.
 */
@Composable
private fun BrushSidebar(
    vm: EditorViewModel,
    compact: Boolean,
    onSizeOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sliderHeight = if (compact) 96.dp else 150.dp
    val erasing = vm.toolMode == ToolMode.ERASE
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = modifier,
    ) {
        Column(
            Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VerticalSlider(
                value = if (erasing) vm.eraseWidth else vm.brushSize,
                range = if (erasing) 4f..120f else 1f..60f,
                label = if (erasing) "Eraser size" else "Brush size",
                onChange = { if (erasing) vm.eraseWidth = it else vm.brushSize = it },
                modifier = Modifier.height(sliderHeight),
            )
            Surface(
                onClick = onSizeOptions,
                shape = RoundedCornerShape(6.dp),
                color = Color.Transparent,
                modifier = Modifier.size(36.dp, 30.dp).semantics { contentDescription = "Size options" },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(18.dp)
                            .background(Color.Transparent, RoundedCornerShape(4.dp))
                            .padding(0.dp)
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawRoundRect(
                                color = Color.Gray,
                                cornerRadius = CornerRadius(4.dp.toPx()),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()),
                            )
                        }
                    }
                }
            }
            VerticalSlider(
                value = vm.brushOpacity,
                range = 0.05f..1f,
                label = "Brush opacity",
                onChange = { vm.brushOpacity = it },
                modifier = Modifier.height(sliderHeight),
            )
            HorizontalDivider(Modifier.width(26.dp))
            IconButton(onClick = { vm.undo() }, enabled = vm.canUndo, modifier = Modifier.size(36.dp)) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
            }
            IconButton(onClick = { vm.redo() }, enabled = vm.canRedo, modifier = Modifier.size(36.dp)) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
            }
        }
    }
}

/** Vertical slider (drag up = more), styled like the iOS sidebar slider. */
@Composable
private fun VerticalSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val span = range.endInclusive - range.start
    val t = ((value - range.start) / span).coerceIn(0f, 1f)
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    Canvas(
        modifier
            .width(36.dp)
            .semantics {
                contentDescription = label
                stateDescription = "${(t * 100).roundToInt()} percent"
            }
            .pointerInput(range) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun update(y: Float) {
                        val f = 1f - (y / size.height).coerceIn(0f, 1f)
                        onChange(range.start + f * span)
                    }
                    update(down.position.y)
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        update(ch.position.y)
                        ch.consume()
                    }
                }
            }
    ) {
        val bar = 8.dp.toPx()
        val x = (size.width - bar) / 2f
        drawRoundRect(track, Offset(x, 0f), Size(bar, size.height), CornerRadius(bar / 2f))
        val filled = max(bar, size.height * t)
        drawRoundRect(primary.copy(alpha = 0.8f), Offset(x, size.height - filled), Size(bar, filled),
            CornerRadius(bar / 2f))
        val thumbW = 26.dp.toPx(); val thumbH = 16.dp.toPx()
        val ty = (size.height - thumbH) * (1f - t)
        drawRoundRect(Color.Black.copy(alpha = 0.18f), Offset((size.width - thumbW) / 2f, ty + 1.5f),
            Size(thumbW, thumbH), CornerRadius(5.dp.toPx()))
        drawRoundRect(Color.White, Offset((size.width - thumbW) / 2f, ty), Size(thumbW, thumbH),
            CornerRadius(5.dp.toPx()))
    }
}

// ---------------------------------------------------------------- Page control

@Composable
private fun PageControl(
    vm: EditorViewModel,
    pagesShown: Boolean,
    onTogglePages: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pagesMenu by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shadowElevation = 4.dp,
        modifier = modifier,
    ) {
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = onTogglePages) {
                Icon(
                    Icons.Filled.ViewModule,
                    contentDescription = if (pagesShown) "Hide pages" else "Show pages",
                    tint = if (pagesShown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = { vm.goToPage(vm.document.currentPageIndex - 1) },
                enabled = vm.document.currentPageIndex > 0,
            ) { Text("▲") }
            Text(
                "Page ${vm.document.currentPageIndex + 1} / ${vm.document.pages.size}",
                style = MaterialTheme.typography.labelLarge,
            )
            IconButton(
                onClick = { vm.goToPage(vm.document.currentPageIndex + 1) },
                enabled = vm.document.currentPageIndex < vm.document.pages.size - 1,
            ) { Text("▼") }
            Box {
                IconButton(onClick = { pagesMenu = true }) { Text("⋯") }
                DropdownMenu(expanded = pagesMenu, onDismissRequest = { pagesMenu = false }) {
                    DropdownMenuItem(text = { Text("Add Page Before") },
                        onClick = { pagesMenu = false; vm.addPage(after = false) })
                    DropdownMenuItem(text = { Text("Add Page After") },
                        onClick = { pagesMenu = false; vm.addPage(after = true) })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Clear Current Page") },
                        onClick = { pagesMenu = false; vm.clearCurrentPage() })
                    DropdownMenuItem(text = { Text("Clear All Pages") },
                        onClick = { pagesMenu = false; vm.clearAllPages() })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Delete Current Page", color = MaterialTheme.colorScheme.error) },
                        onClick = { pagesMenu = false; vm.deleteCurrentPage() })
                    DropdownMenuItem(text = { Text("Delete All Pages", color = MaterialTheme.colorScheme.error) },
                        onClick = { pagesMenu = false; vm.deleteAllPages() })
                }
            }
        }
    }
}
