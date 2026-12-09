package com.sketchbook.app.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/** A single sampled point of a stroke (canvas coordinates, pressure 0..1). */
@Serializable
data class StrokePoint(val x: Float, val y: Float, val p: Float = 1f)

/** A committed vector stroke on a layer. */
@Serializable
data class Stroke(
    val brush: BrushType = BrushType.PEN,
    val colorHex: String = "#111418",
    val width: Float = 5f,
    val points: List<StrokePoint> = emptyList(),
    val isEraser: Boolean = false,
    val eraserWidth: Float = 24f,
    val seed: Long = 0L,
)

/** One drawing layer: an optional raster base image with vector strokes above it. */
@Serializable
data class Layer(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Layer 1",
    val isVisible: Boolean = true,
    val isLocked: Boolean = false,
    val opacity: Float = 1f,
    val strokes: List<Stroke> = emptyList(),
    val imageBase64: String? = null,
    val isReference: Boolean = false,
    /** Blend mode (1.7+; absent in older documents, which decode as Normal). */
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    /** Clipping mask (1.7+): show only where the nearest unclipped layer below has paint. */
    val isClipped: Boolean = false,
)

/** Layer blend modes. Serial names match the iOS app's raw values. */
@Serializable
enum class LayerBlendMode(val title: String, val badge: String) {
    @SerialName("normal") NORMAL("Normal", "N"),
    @SerialName("multiply") MULTIPLY("Multiply", "M"),
    @SerialName("darken") DARKEN("Darken", "D"),
    @SerialName("colorBurn") COLOR_BURN("Colour Burn", "CB"),
    @SerialName("screen") SCREEN("Screen", "S"),
    @SerialName("lighten") LIGHTEN("Lighten", "L"),
    @SerialName("colorDodge") COLOR_DODGE("Colour Dodge", "CD"),
    @SerialName("add") ADD("Add", "A"),
    @SerialName("overlay") OVERLAY("Overlay", "O"),
    @SerialName("softLight") SOFT_LIGHT("Soft Light", "SL"),
    @SerialName("hardLight") HARD_LIGHT("Hard Light", "HL"),
    @SerialName("difference") DIFFERENCE("Difference", "Di"),
    @SerialName("exclusion") EXCLUSION("Exclusion", "E"),
    @SerialName("hue") HUE("Hue", "H"),
    @SerialName("saturation") SATURATION("Saturation", "Sa"),
    @SerialName("color") COLOR("Colour", "C"),
    @SerialName("luminosity") LUMINOSITY("Luminosity", "Lu"),
}

/** A page in the sketchbook — its own layer stack. */
@Serializable
data class Page(
    val id: String = UUID.randomUUID().toString(),
    val layers: List<Layer> = listOf(Layer(name = "Layer 1")),
    val activeLayerIndex: Int = 0,
)

/** The persisted sketch document (JSON `.sketch` file in app storage). */
@Serializable
data class SketchDocument(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Untitled",
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis(),
    val template: TemplateKind = TemplateKind.BLANK,
    val canvasWidth: Float = 2048f,
    val canvasHeight: Float = 1536f,
    val backgroundHex: String = "#FFFFFF",
    val pages: List<Page> = listOf(Page()),
    val currentPageIndex: Int = 0,
    val thumbnailBase64: String? = null,
    val isFavorite: Boolean = false,
) {
    val currentPage: Page get() = pages[currentPageIndex.coerceIn(0, pages.size - 1)]
    val fileName: String get() = "$id.sketch"
}

enum class TemplateKind(val title: String) {
    BLANK("Blank"),
    RING_FILE("Ring File"),
    RULED("Ruled"),
    GRID("Grid"),
    DOT_GRID("Dot Grid"),
    ISOMETRIC("Isometric"),
    STORYBOARD("Storyboard"),
    MUSIC_STAFF("Music Staff"),
    /** Full-colour procedural night scene to paint over (1.7). */
    MOONLIT_NIGHT("Moonlit Night"),
    /** The same scene as line art to colour in (1.7). */
    MOONLIT_NIGHT_OUTLINE("Night Outline"),
}

/**
 * Graphite pencil grades: a real line width (canvas units) and grey level
 * (0 = black). Hard grades draw a fine grey line, soft grades a broad black one
 * (same ladder as iOS 1.8).
 */
enum class PencilGrade(val title: String, val pointWidth: Float, val whiteLevel: Float) {
    H2("2H", 2.5f, 0.42f),
    H("H", 3.1f, 0.32f),
    HB("HB", 3.9f, 0.22f),
    B2("2B", 5.2f, 0.12f),
    B4("4B", 7f, 0.05f),
    B6("6B", 9.5f, 0f);

    val hex: String
        get() {
            val v = (whiteLevel * 255).toInt().coerceIn(0, 255)
            return "#%02X%02X%02X".format(v, v, v)
        }
}

enum class ShapeKind(val title: String, val canFill: Boolean = true) {
    RECTANGLE("Rectangle"),
    ELLIPSE("Circle"),
    TRIANGLE("Triangle"),
    DIAMOND("Diamond"),
    STAR("Star"),
    PENTAGON("Pentagon"),
    HEXAGON("Hexagon"),
    ARROW("Arrow"),
    HEART("Heart"),
    LINE("Line", canFill = false),
}

enum class SymmetryMode(val title: String) {
    OFF("Off"), VERTICAL("Vertical"), HORIZONTAL("Horizontal"), QUAD("Quad")
}

/** Canvas size presets (portrait pixel sizes; landscape flips, except square). */
enum class CanvasPreset(val title: String, val subtitle: String, val pw: Int, val ph: Int) {
    SQUARE("Square", "1:1", 2048, 2048),
    STANDARD("Standard", "3:4", 1536, 2048),
    WIDE("Wide", "9:16", 1170, 2080),
    A4("A4", "ISO A4", 1654, 2339),
    LETTER("Letter", "US Letter", 1700, 2200);

    fun width(landscape: Boolean): Int = if (landscape && this != SQUARE) ph else pw
    fun height(landscape: Boolean): Int = if (landscape && this != SQUARE) pw else ph
}

enum class PaperColor(val title: String, val hex: String) {
    WHITE("White", "#FFFFFF"),
    CREAM("Cream", "#FBF6EC"),
    GRAY("Gray", "#3A3D42"),
    BLACK("Black", "#111418"),
}
