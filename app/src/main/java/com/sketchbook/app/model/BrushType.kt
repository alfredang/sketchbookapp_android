package com.sketchbook.app.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** pi as a Float, for particle angles. */
const val PIF = 3.1415927f

/**
 * The base ink model a brush is built on (mirrors the seven PencilKit ink types
 * the iOS library uses). [com.sketchbook.app.drawing.BrushRenderer] gives each
 * one its own character on the Android canvas.
 */
enum class InkKind { PEN, PENCIL, MARKER, MONOLINE, FOUNTAIN_PEN, WATERCOLOR, CRAYON }

/** Particle shapes a stamp brush can scatter. */
enum class StampShape {
    DOT, SPARKLE, STAR6, STAR5, HEART, RING, PETAL, LEAF, FLOWER,
    BLADE, DASH, CROSS, FLAKE, SQUARE, TRIANGLE, DROP
}

/**
 * Recipe for a particle ("stamp") brush: which shapes it scatters along the drag,
 * how densely, how big, and how much they vary in colour. Sizes, spacing and
 * scatter are multiples of the brush size.
 */
data class StampStyle(
    val shapes: List<StampShape>,
    /** Relative weights (same order as [shapes]); empty = equal. */
    val weights: List<Float> = emptyList(),
    /** Distance between bursts along the path. */
    val spacing: Float = 1.1f,
    /** Jitter radius around the path. */
    val scatter: Float = 2.2f,
    val perBurst: IntRange = 1..2,
    /** Particle size range (x brush size). */
    val size: ClosedFloatingPointRange<Float> = 0.45f..1.0f,
    val alpha: ClosedFloatingPointRange<Float> = 0.35f..1.0f,
    /** Random rotation either side of the base angle (radians). */
    val rotationJitter: Float = 0.6f,
    /** Base angle (radians); null = 0. */
    val angle: Float? = null,
    /** Rotate each particle to the stroke direction (plus [angle]). */
    val followDirection: Boolean = false,
    /** 0 = brush colour only ... 1 = any hue. */
    val hueJitter: Float = 0f,
    val brightnessJitter: Float = 0f,
    /** Random mix toward white, 0..1 (glitter highlights, snow). */
    val whiteMix: Float = 0f,
    /** Lay particles on an even grid along the path (halftone, pixels). */
    val regular: Boolean = false,
) {
    companion object {
        /** The original Stardust sprinkle. */
        val STARDUST = StampStyle(
            shapes = listOf(StampShape.DOT, StampShape.SPARKLE, StampShape.STAR6),
            weights = listOf(0.5f, 0.35f, 0.15f),
        )
    }
}

/** Post-processing a brush applies to each stroke (see StrokeEffects). */
sealed class StrokeEffect {
    /** Soft translucent halo under the line; [core] adds a hot white centre. */
    data class Glow(val spread: Float, val core: Boolean) : StrokeEffect()
    /** Replace the line with [count] thin parallel strands (bristles, rails). */
    data class Strands(val count: Int, val spread: Float, val jitter: Float) : StrokeEffect()
    /** Keep the line and add loose, wobbly copies. */
    data class Sketchy(val copies: Int, val wobble: Float) : StrokeEffect()
    /** Bubble-letter look: the line with a lighter inner line. */
    data class Outline(val inner: Int = 0xFFFFFFFF.toInt()) : StrokeEffect()
    /** Offset darker copy underneath (offsets x line width). */
    data class Shadow(val dx: Float, val dy: Float, val alpha: Float) : StrokeEffect()
    /** Break the line into dashes (lengths x width). */
    data class Dashed(val dash: Float, val gap: Float) : StrokeEffect()
    /** Hue shifts along the line; [range] 1 = full rainbow. */
    data class Rainbow(val segment: Float, val range: Float) : StrokeEffect()
    /** Zig-zag the path (lightning). [step] is in resampled points. */
    data class Jagged(val amplitude: Float, val step: Float) : StrokeEffect()
    /** Sprinkle particles along the line. */
    data class Sprinkle(val style: StampStyle, val every: Float, val size: Float) : StrokeEffect()
}

private typealias S = StampShape
private typealias I = InkKind
private typealias C = BrushType.Category

/**
 * One brush in the library: an ink model tuned with a characteristic width and
 * opacity, optionally post-processed by [StrokeEffect]s or replaced by a particle
 * [StampStyle]. Identified by a stable [id] (the same ids as the iOS app) that is
 * persisted in documents and settings, so shipped ids must never change.
 */
@Serializable(with = BrushTypeSerializer::class)
class BrushType internal constructor(
    val id: String,
    val title: String,
    val category: Category,
    val ink: InkKind,
    /** Characteristic width for previews. */
    val defaultWidth: Float,
    /** Folded into the stroke colour's alpha. */
    val opacity: Float = 1f,
    val effects: List<StrokeEffect> = emptyList(),
    /** When set, this is a particle brush: drags scatter stamps instead of ink. */
    val stamp: StampStyle? = null,
) {
    val isStamp: Boolean get() = stamp != null

    /** Whether the line width follows stylus pressure. */
    val pressureSensitive: Boolean
        get() = ink == InkKind.PEN || ink == InkKind.FOUNTAIN_PEN || ink == InkKind.PENCIL || id == "ink"

    /** Soft (blurred) edge radius factor, 0 = crisp. */
    val softness: Float
        get() = LEGACY_SOFTNESS[id] ?: when {
            category == Category.AIRBRUSHING -> if (id == "hardAirbrush") 0.35f else 0.9f
            ink == InkKind.WATERCOLOR -> 0.5f
            ink == InkKind.CRAYON -> 0.25f
            else -> 0f
        }

    /** Flat-ended stroke (the 1.0 Marker and Highlighter look). */
    val squareCap: Boolean get() = id == "marker" || id == "highlighter"

    /** Pressure, speed, jitter and taper response (1.8). */
    val dynamics: BrushDynamics get() = BrushDynamics.of(this)

    /** This brush's own width limits (canvas units) that the size slider maps onto. */
    val nativeSizeRange: ClosedFloatingPointRange<Float>
        get() = dynamics.sizeRange ?: (defaultWidth * 0.25f).coerceAtLeast(0.5f)..(defaultWidth * 2.6f)

    /** Stroke width for a size-slider value ([MIN_SIZE]..[MAX_SIZE]). */
    fun mapSize(slider: Float): Float {
        val r = nativeSizeRange
        val t = ((slider - MIN_SIZE) / (MAX_SIZE - MIN_SIZE)).coerceIn(0f, 1f)
        return r.start + t * (r.endInclusive - r.start)
    }

    /** Inverse of [mapSize]: the slider value that draws [width] wide. */
    fun nominalSize(width: Float): Float {
        val r = nativeSizeRange
        val t = ((width - r.start) / (r.endInclusive - r.start).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
        return MIN_SIZE + t * (MAX_SIZE - MIN_SIZE)
    }

    override fun equals(other: Any?): Boolean = other is BrushType && other.id == id
    override fun hashCode(): Int = id.hashCode()
    override fun toString(): String = id

    enum class Category(val title: String) {
        SPARKLES("Sparkles"),
        SKETCHING("Sketching"),
        INKING("Inking"),
        DRAWING("Drawing"),
        PAINTING("Painting"),
        ARTISTIC("Artistic"),
        CALLIGRAPHY("Calligraphy"),
        AIRBRUSHING("Airbrushing"),
        SPRAY_PAINTS("Spray Paints"),
        TEXTURES("Textures"),
        ABSTRACT("Abstract"),
        CHARCOALS("Charcoals"),
        ELEMENTS("Elements"),
        LUMINANCE("Luminance"),
        INDUSTRIAL("Industrial"),
        ORGANIC("Organic"),
        WATER("Water"),
        RETRO("Retro"),
        VINTAGE("Vintage"),
        TOUCHUPS("Touch-ups"),
    }

    companion object {
        const val MIN_SIZE = 1f
        const val MAX_SIZE = 60f

        /**
         * Brush ids written by Android 1.0 (enum constant names) mapped to the
         * shared library ids, so 1.0 documents and settings keep loading.
         */
        val LEGACY_IDS: Map<String, String> = mapOf(
            "PEN" to "pen", "FOUNTAIN" to "fountain", "MONOLINE" to "monoline",
            "TECHNICAL" to "technical", "GEL" to "gel", "BRUSH_PEN" to "brushPen",
            "PENCIL" to "pencil", "CHARCOAL" to "charcoal", "CRAYON" to "crayon",
            "CHALK" to "chalk", "PASTEL" to "pastel", "MARKER" to "marker",
            "HIGHLIGHTER" to "highlighter", "OIL" to "oil", "GOUACHE" to "gouache",
            "ACRYLIC" to "acrylic", "WATERCOLOR" to "watercolor", "AIRBRUSH" to "airbrush",
            "INK" to "ink", "STARDUST" to "stardust",
        )

        /** Edge softness the 1.0 renderer used, kept so old strokes look the same. */
        private val LEGACY_SOFTNESS: Map<String, Float> = mapOf(
            "charcoal" to 0.35f, "chalk" to 0.35f, "pastel" to 0.35f,
            "watercolor" to 0.5f, "ink" to 0.5f, "airbrush" to 1.0f,
            "oil" to 0.2f, "gouache" to 0.2f, "crayon" to 0f,
        )

        private fun b(
            id: String, title: String, category: Category,
            ink: InkKind, width: Float, opacity: Float = 1f,
            effects: List<StrokeEffect> = emptyList(), stamp: StampStyle? = null,
        ) = BrushType(id, title, category, ink, width, opacity, effects, stamp)

        // Reusable particle recipes (same tuning as the iOS library).
        private val glitter = StampStyle(shapes = listOf(S.DOT, S.SPARKLE), weights = listOf(0.75f, 0.25f),
                                                spacing = 0.5f, scatter = 1.2f, perBurst = 2..4,
                                                size = 0.3f..0.8f, alpha = 0.5f..1f, brightnessJitter = 0.25f,
                                                whiteMix = 0.5f)
        private val fairyDust = StampStyle(shapes = listOf(S.DOT, S.SPARKLE, S.STAR6), weights = listOf(0.5f, 0.3f, 0.2f),
                                                  spacing = 0.9f, scatter = 2.6f, perBurst = 1..3,
                                                  size = 0.4f..1.0f, alpha = 0.4f..1f, whiteMix = 0.6f)
        private val stars5 = StampStyle(shapes = listOf(S.STAR5), spacing = 1.6f, scatter = 2.0f,
                                               perBurst = 1..1, size = 0.5f..1.3f, alpha = 0.7f..1f,
                                               rotationJitter = 0.5f)
        private val hearts = StampStyle(shapes = listOf(S.HEART), spacing = 1.7f, scatter = 2.0f,
                                               perBurst = 1..1, size = 0.5f..1.3f, alpha = 0.7f..1f,
                                               rotationJitter = 0.4f)
        private val spray = StampStyle(shapes = listOf(S.DOT), spacing = 0.25f, scatter = 1.0f,
                                              perBurst = 5..9, size = 0.03f..0.09f, alpha = 0.5f..1f,
                                              rotationJitter = 0f)
        private val grain = StampStyle(shapes = listOf(S.DOT), spacing = 0.3f, scatter = 1.3f,
                                              perBurst = 6..10, size = 0.02f..0.06f, alpha = 0.15f..0.6f,
                                              rotationJitter = 0f, brightnessJitter = 0.15f)
        private val leaves = StampStyle(shapes = listOf(S.LEAF), spacing = 1.4f, scatter = 1.6f,
                                               perBurst = 1..2, size = 0.6f..1.2f, alpha = 0.75f..1f,
                                               rotationJitter = PIF, hueJitter = 0.06f, brightnessJitter = 0.15f)
        private val confetti = StampStyle(shapes = listOf(S.SQUARE, S.DASH, S.TRIANGLE, S.RING),
                                                 spacing = 1.0f, scatter = 2.4f, perBurst = 1..3,
                                                 size = 0.3f..0.8f, alpha = 0.85f..1f, rotationJitter = PIF,
                                                 hueJitter = 1f)
        private val splatter = StampStyle(shapes = listOf(S.DOT), spacing = 0.8f, scatter = 2.6f,
                                                 perBurst = 1..4, size = 0.05f..0.7f, alpha = 0.8f..1f,
                                                 rotationJitter = 0f)

        /** The full brush library, grouped by category (display order). */
        val library: List<BrushType> = listOf(
            // ── Sparkles: particle brushes ───────────────────────────────────
            b("stardust", "Stardust", C.SPARKLES, ink = I.MARKER, width = 20f, stamp = StampStyle.STARDUST),
            b("starScatter", "Star Scatter", C.SPARKLES, ink = I.MARKER, width = 20f, stamp = stars5),
            b("rainbowStars", "Rainbow Stars", C.SPARKLES, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.STAR5, S.DOT), weights = listOf(0.6f, 0.4f), spacing = 1.3f, scatter = 2.2f,
                                        perBurst = 1..2, size = 0.5f..1.2f, alpha = 0.85f..1f, hueJitter = 1f)),
            b("twinkle", "Twinkle", C.SPARKLES, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.SPARKLE), spacing = 1.5f, scatter = 2.0f, perBurst = 1..1,
                                        size = 0.5f..1.4f, alpha = 0.6f..1f, rotationJitter = 0.3f, whiteMix = 0.3f)),
            b("glitter", "Glitter", C.SPARKLES, ink = I.MARKER, width = 16f, stamp = glitter),
            b("rainbowGlitter", "Rainbow Glitter", C.SPARKLES, ink = I.MARKER, width = 16f,
                      stamp = StampStyle(shapes = listOf(S.DOT, S.SPARKLE), weights = listOf(0.75f, 0.25f), spacing = 0.5f, scatter = 1.2f,
                                        perBurst = 2..4, size = 0.3f..0.8f, alpha = 0.6f..1f, hueJitter = 1f, whiteMix = 0.3f)),
            b("fairyDust", "Fairy Dust", C.SPARKLES, ink = I.MARKER, width = 20f, stamp = fairyDust),
            b("starryNight", "Starry Night", C.SPARKLES, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.DOT, S.SPARKLE, S.STAR5), weights = listOf(0.6f, 0.25f, 0.15f), spacing = 1.0f,
                                        scatter = 3.0f, perBurst = 1..3, size = 0.4f..1.1f, alpha = 0.4f..1f, whiteMix = 0.5f)),
            b("hearts", "Hearts", C.SPARKLES, ink = I.MARKER, width = 22f, stamp = hearts),
            b("rainbowHearts", "Rainbow Hearts", C.SPARKLES, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.HEART), spacing = 1.6f, scatter = 2.0f, perBurst = 1..1,
                                        size = 0.5f..1.2f, alpha = 0.85f..1f, rotationJitter = 0.4f, hueJitter = 1f)),
            b("confetti", "Confetti", C.SPARKLES, ink = I.MARKER, width = 18f, stamp = confetti),
            b("flowerScatter", "Flower Scatter", C.SPARKLES, ink = I.MARKER, width = 24f,
                      stamp = StampStyle(shapes = listOf(S.FLOWER), spacing = 1.8f, scatter = 1.8f, perBurst = 1..1,
                                        size = 0.6f..1.2f, alpha = 0.85f..1f, rotationJitter = PIF, hueJitter = 0.08f)),
            b("magicWand", "Magic Wand", C.SPARKLES, ink = I.PEN, width = 6f,
                      effects = listOf(StrokeEffect.Glow(spread = 1.4f, core = true), StrokeEffect.Sprinkle(fairyDust, every = 0.5f, size = 4f))),
            b("glitterPen", "Glitter Pen", C.SPARKLES, ink = I.PEN, width = 6f,
                      effects = listOf(StrokeEffect.Sprinkle(glitter, every = 0.35f, size = 4f))),
            b("starTrail", "Star Trail", C.SPARKLES, ink = I.MONOLINE, width = 4f,
                      effects = listOf(StrokeEffect.Sprinkle(stars5, every = 0.6f, size = 5f))),
            b("heartTrail", "Heart Trail", C.SPARKLES, ink = I.PEN, width = 5f,
                      effects = listOf(StrokeEffect.Sprinkle(hearts, every = 0.7f, size = 5f))),

            // ── Sketching ───────────────────────────────────────────────────
            b("pencil", "Pencil", C.SKETCHING, ink = I.PENCIL, width = 4f),
            b("looseSketch", "Loose Sketch", C.SKETCHING, ink = I.PENCIL, width = 4f, opacity = 0.85f,
                      effects = listOf(StrokeEffect.Sketchy(copies = 2, wobble = 0.8f))),
            b("softGraphite", "Soft Graphite", C.SKETCHING, ink = I.PENCIL, width = 10f, opacity = 0.8f),
            b("hardLead", "Hard Lead", C.SKETCHING, ink = I.PENCIL, width = 2f, opacity = 0.7f),
            b("colouredPencil", "Coloured Pencil", C.SKETCHING, ink = I.PENCIL, width = 6f, opacity = 0.9f),
            b("construction", "Construction Line", C.SKETCHING, ink = I.MONOLINE, width = 2f, opacity = 0.4f),
            b("graphiteStick", "Graphite Stick", C.SKETCHING, ink = I.PENCIL, width = 12f,
                      effects = listOf(StrokeEffect.Strands(count = 3, spread = 0.8f, jitter = 0.6f))),
            b("hatching", "Hatching", C.SKETCHING, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.DASH), spacing = 0.25f, scatter = 0.15f, perBurst = 1..1,
                                        size = 0.9f..1.1f, alpha = 0.6f..0.9f, rotationJitter = 0.05f, angle = -PIF / 4f)),
            b("crossHatch", "Cross Hatch", C.SKETCHING, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.CROSS), spacing = 0.3f, scatter = 0.2f, perBurst = 1..1,
                                        size = 0.9f..1.1f, alpha = 0.5f..0.85f, rotationJitter = 0.05f, angle = PIF / 4f)),

            // ── Inking ──────────────────────────────────────────────────────
            b("pen", "Studio Pen", C.INKING, ink = I.PEN, width = 5f),
            b("fountain", "Fountain Pen", C.INKING, ink = I.FOUNTAIN_PEN, width = 7f),
            b("monoline", "Monoline", C.INKING, ink = I.MONOLINE, width = 5f),
            b("technical", "Technical Pen", C.INKING, ink = I.MONOLINE, width = 3f),
            b("gel", "Gel Pen", C.INKING, ink = I.PEN, width = 8f, opacity = 0.95f),
            b("brushPen", "Brush Pen", C.INKING, ink = I.PEN, width = 10f, opacity = 0.9f),
            b("dryInk", "Dry Ink", C.INKING, ink = I.PEN, width = 8f,
                      effects = listOf(StrokeEffect.Strands(count = 3, spread = 0.5f, jitter = 0.5f))),
            b("thickLiner", "Thick Liner", C.INKING, ink = I.PEN, width = 16f),
            b("mappingPen", "Mapping Pen", C.INKING, ink = I.FOUNTAIN_PEN, width = 2f),
            b("dottedLiner", "Dotted Liner", C.INKING, ink = I.PEN, width = 6f,
                      effects = listOf(StrokeEffect.Dashed(dash = 0.15f, gap = 1.4f))),

            // ── Drawing ─────────────────────────────────────────────────────
            b("feltTip", "Felt Tip", C.DRAWING, ink = I.MARKER, width = 8f, opacity = 0.9f),
            b("fineliner", "Fineliner", C.DRAWING, ink = I.MONOLINE, width = 2f),
            b("ballpoint", "Ballpoint", C.DRAWING, ink = I.PEN, width = 2f, opacity = 0.85f),
            b("fibrePen", "Fibre Pen", C.DRAWING, ink = I.PEN, width = 6f,
                      effects = listOf(StrokeEffect.Strands(count = 2, spread = 0.25f, jitter = 0.3f))),
            b("gelRoller", "Gel Roller", C.DRAWING, ink = I.PEN, width = 4f, opacity = 0.95f),
            b("permanentMarker", "Permanent Marker", C.DRAWING, ink = I.MARKER, width = 14f, opacity = 0.95f),
            b("brushMarker", "Brush Marker", C.DRAWING, ink = I.FOUNTAIN_PEN, width = 12f, opacity = 0.9f),

            // ── Painting ────────────────────────────────────────────────────
            b("oil", "Oil Paint", C.PAINTING, ink = I.MARKER, width = 20f, opacity = 0.85f,
                      effects = listOf(StrokeEffect.Strands(count = 5, spread = 0.9f, jitter = 0.4f))),
            b("gouache", "Gouache", C.PAINTING, ink = I.MARKER, width = 20f, opacity = 0.7f),
            b("acrylic", "Acrylic", C.PAINTING, ink = I.MARKER, width = 16f),
            b("flatBrush", "Flat Brush", C.PAINTING, ink = I.MARKER, width = 24f,
                      effects = listOf(StrokeEffect.Strands(count = 6, spread = 1.0f, jitter = 0.35f))),
            b("roundBristle", "Round Bristle", C.PAINTING, ink = I.MARKER, width = 18f,
                      effects = listOf(StrokeEffect.Strands(count = 5, spread = 0.8f, jitter = 0.5f))),
            b("dryBrush", "Dry Brush", C.PAINTING, ink = I.PEN, width = 22f,
                      effects = listOf(StrokeEffect.Strands(count = 9, spread = 1.3f, jitter = 0.9f))),
            b("thickPaint", "Thick Paint", C.PAINTING, ink = I.MARKER, width = 24f, opacity = 0.95f,
                      effects = listOf(StrokeEffect.Shadow(dx = 0.08f, dy = 0.1f, alpha = 0.25f))),
            b("wetBlend", "Wet Blend", C.PAINTING, ink = I.WATERCOLOR, width = 30f, opacity = 0.6f),
            b("paletteKnife", "Palette Knife", C.PAINTING, ink = I.MARKER, width = 28f,
                      effects = listOf(StrokeEffect.Strands(count = 2, spread = 0.2f, jitter = 0.1f))),

            // ── Artistic ────────────────────────────────────────────────────
            b("pastel", "Soft Pastel", C.ARTISTIC, ink = I.CRAYON, width = 16f, opacity = 0.7f),
            b("chalk", "Chalk", C.ARTISTIC, ink = I.CRAYON, width = 14f, opacity = 0.6f),
            b("crayon", "Crayon", C.ARTISTIC, ink = I.CRAYON, width = 12f, opacity = 0.85f),
            b("oilPastel", "Oil Pastel", C.ARTISTIC, ink = I.CRAYON, width = 16f,
                      effects = listOf(StrokeEffect.Strands(count = 3, spread = 0.5f, jitter = 0.4f))),
            b("conte", "Conté", C.ARTISTIC, ink = I.CRAYON, width = 10f, opacity = 0.8f),
            b("sponge", "Sponge", C.ARTISTIC, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.35f, scatter = 1.0f, perBurst = 4..7,
                                        size = 0.08f..0.3f, alpha = 0.25f..0.7f, rotationJitter = 0f, brightnessJitter = 0.1f)),
            b("stipple", "Stipple", C.ARTISTIC, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.45f, scatter = 1.1f, perBurst = 2..4,
                                        size = 0.08f..0.14f, alpha = 0.9f..1f, rotationJitter = 0f)),
            b("pointillist", "Pointillist", C.ARTISTIC, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.4f, scatter = 1.2f, perBurst = 2..4,
                                        size = 0.15f..0.3f, alpha = 0.85f..1f, rotationJitter = 0f,
                                        hueJitter = 0.08f, brightnessJitter = 0.2f)),
            b("scribbler", "Scribbler", C.ARTISTIC, ink = I.PEN, width = 3f,
                      effects = listOf(StrokeEffect.Sketchy(copies = 3, wobble = 2.5f))),

            // ── Calligraphy ─────────────────────────────────────────────────
            b("chiselNib", "Chisel Nib", C.CALLIGRAPHY, ink = I.FOUNTAIN_PEN, width = 12f),
            b("copperplate", "Copperplate", C.CALLIGRAPHY, ink = I.FOUNTAIN_PEN, width = 6f),
            b("brushScript", "Brush Script", C.CALLIGRAPHY, ink = I.FOUNTAIN_PEN, width = 16f),
            b("monoScript", "Monoline Script", C.CALLIGRAPHY, ink = I.MONOLINE, width = 6f),
            b("shadedScript", "Shaded Script", C.CALLIGRAPHY, ink = I.FOUNTAIN_PEN, width = 12f,
                      effects = listOf(StrokeEffect.Shadow(dx = 0.25f, dy = 0.25f, alpha = 0.35f))),
            b("outlineScript", "Outline Script", C.CALLIGRAPHY, ink = I.FOUNTAIN_PEN, width = 16f,
                      effects = listOf(StrokeEffect.Outline())),
            b("chalkLettering", "Chalk Lettering", C.CALLIGRAPHY, ink = I.CRAYON, width = 8f),

            // ── Airbrushing ─────────────────────────────────────────────────
            b("airbrush", "Airbrush", C.AIRBRUSHING, ink = I.MARKER, width = 26f, opacity = 0.35f),
            b("softAirbrush", "Soft Airbrush", C.AIRBRUSHING, ink = I.MARKER, width = 30f, opacity = 0.18f,
                      effects = listOf(StrokeEffect.Glow(spread = 1.2f, core = false))),
            b("mediumAirbrush", "Medium Airbrush", C.AIRBRUSHING, ink = I.MARKER, width = 26f, opacity = 0.4f),
            b("hardAirbrush", "Hard Airbrush", C.AIRBRUSHING, ink = I.MARKER, width = 22f, opacity = 0.65f),
            b("fadeSpray", "Fade Spray", C.AIRBRUSHING, ink = I.MARKER, width = 30f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.25f, scatter = 1.4f, perBurst = 6..10,
                                        size = 0.02f..0.07f, alpha = 0.2f..0.6f, rotationJitter = 0f)),
            b("softBlush", "Soft Blush", C.AIRBRUSHING, ink = I.WATERCOLOR, width = 36f, opacity = 0.25f),
            b("mist", "Mist", C.AIRBRUSHING, ink = I.MARKER, width = 34f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.3f, scatter = 1.6f, perBurst = 6..10,
                                        size = 0.02f..0.05f, alpha = 0.1f..0.35f, rotationJitter = 0f)),

            // ── Spray Paints ────────────────────────────────────────────────
            b("sprayCan", "Spray Can", C.SPRAY_PAINTS, ink = I.MARKER, width = 24f, stamp = spray),
            b("fatCap", "Fat Cap", C.SPRAY_PAINTS, ink = I.MARKER, width = 34f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.2f, scatter = 1.4f, perBurst = 8..12,
                                        size = 0.03f..0.1f, alpha = 0.5f..1f, rotationJitter = 0f)),
            b("splatter", "Splatter", C.SPRAY_PAINTS, ink = I.MARKER, width = 22f, stamp = splatter),
            b("drips", "Drips", C.SPRAY_PAINTS, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.DROP, S.DOT), weights = listOf(0.4f, 0.6f), spacing = 0.9f, scatter = 1.5f,
                                        perBurst = 1..3, size = 0.2f..0.8f, alpha = 0.85f..1f, rotationJitter = 0.1f, angle = PIF)),
            b("flicks", "Flicks", C.SPRAY_PAINTS, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.DASH), spacing = 0.7f, scatter = 1.6f, perBurst = 1..3,
                                        size = 0.2f..0.6f, alpha = 0.7f..1f, rotationJitter = 0.4f, followDirection = true)),
            b("speckle", "Speckle", C.SPRAY_PAINTS, ink = I.MARKER, width = 24f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.6f, scatter = 2.2f, perBurst = 2..4,
                                        size = 0.03f..0.12f, alpha = 0.7f..1f, rotationJitter = 0f)),
            b("graffiti", "Graffiti Marker", C.SPRAY_PAINTS, ink = I.MARKER, width = 20f, opacity = 0.95f,
                      effects = listOf(StrokeEffect.Sprinkle(splatter, every = 1.0f, size = 1.5f))),

            // ── Textures ────────────────────────────────────────────────────
            b("grain", "Grain", C.TEXTURES, ink = I.MARKER, width = 28f, stamp = grain),
            b("canvasWeave", "Canvas Weave", C.TEXTURES, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.CROSS), spacing = 0.35f, scatter = 0.9f, perBurst = 2..3,
                                        size = 0.15f..0.25f, alpha = 0.3f..0.6f, rotationJitter = 0.05f)),
            b("halftone", "Halftone", C.TEXTURES, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.7f, scatter = 0f, perBurst = 1..1,
                                        size = 0.5f..0.5f, alpha = 1f..1f, rotationJitter = 0f, regular = true)),
            b("staticNoise", "Static", C.TEXTURES, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.SQUARE), spacing = 0.3f, scatter = 1.2f, perBurst = 4..8,
                                        size = 0.05f..0.12f, alpha = 0.3f..0.9f, rotationJitter = 0f, brightnessJitter = 0.4f)),
            b("woodGrain", "Wood Grain", C.TEXTURES, ink = I.PENCIL, width = 16f,
                      effects = listOf(StrokeEffect.Strands(count = 7, spread = 1.4f, jitter = 0.7f))),
            b("sandpaper", "Sandpaper", C.TEXTURES, ink = I.MARKER, width = 24f,
                      stamp = StampStyle(shapes = listOf(S.DOT, S.DASH), weights = listOf(0.8f, 0.2f), spacing = 0.3f, scatter = 1.2f,
                                        perBurst = 4..7, size = 0.04f..0.15f, alpha = 0.3f..0.8f, rotationJitter = PIF)),
            b("burlap", "Burlap", C.TEXTURES, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.CROSS), spacing = 0.4f, scatter = 1.0f, perBurst = 2..4,
                                        size = 0.2f..0.35f, alpha = 0.4f..0.8f, rotationJitter = 0.2f, brightnessJitter = 0.15f)),

            // ── Abstract ────────────────────────────────────────────────────
            b("rainbow", "Rainbow", C.ABSTRACT, ink = I.PEN, width = 10f,
                      effects = listOf(StrokeEffect.Rainbow(segment = 1.5f, range = 1f))),
            b("gradientInk", "Gradient Ink", C.ABSTRACT, ink = I.MARKER, width = 14f,
                      effects = listOf(StrokeEffect.Rainbow(segment = 1.2f, range = 0.25f))),
            b("ribbons", "Ribbons", C.ABSTRACT, ink = I.PEN, width = 18f,
                      effects = listOf(StrokeEffect.Strands(count = 4, spread = 1.6f, jitter = 0f), StrokeEffect.Rainbow(segment = 3f, range = 0.5f))),
            b("geometric", "Geometric", C.ABSTRACT, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.TRIANGLE, S.SQUARE), spacing = 1.2f, scatter = 1.8f, perBurst = 1..2,
                                        size = 0.5f..1.2f, alpha = 0.6f..1f, rotationJitter = PIF, hueJitter = 0.15f)),
            b("bokeh", "Bokeh", C.ABSTRACT, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 1.0f, scatter = 2.0f, perBurst = 1..2,
                                        size = 0.5f..1.6f, alpha = 0.15f..0.45f, rotationJitter = 0f, hueJitter = 0.1f)),
            b("circles", "Circles", C.ABSTRACT, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.RING), spacing = 1.2f, scatter = 1.6f, perBurst = 1..2,
                                        size = 0.4f..1.4f, alpha = 0.6f..1f)),
            b("shards", "Shards", C.ABSTRACT, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.TRIANGLE), spacing = 0.9f, scatter = 1.4f, perBurst = 1..2,
                                        size = 0.3f..0.9f, alpha = 0.7f..1f, rotationJitter = 0.5f, followDirection = true,
                                        brightnessJitter = 0.25f)),

            // ── Charcoals ───────────────────────────────────────────────────
            b("charcoal", "Charcoal", C.CHARCOALS, ink = I.PENCIL, width = 10f, opacity = 0.7f),
            b("willowCharcoal", "Willow Charcoal", C.CHARCOALS, ink = I.PENCIL, width = 8f, opacity = 0.75f,
                      effects = listOf(StrokeEffect.Strands(count = 3, spread = 0.6f, jitter = 0.5f))),
            b("compressedCharcoal", "Compressed Charcoal", C.CHARCOALS, ink = I.CRAYON, width = 16f, opacity = 0.9f),
            b("charcoalBlock", "Charcoal Block", C.CHARCOALS, ink = I.CRAYON, width = 22f,
                      effects = listOf(StrokeEffect.Strands(count = 5, spread = 1.2f, jitter = 0.6f))),
            b("smudgeCharcoal", "Smudge Charcoal", C.CHARCOALS, ink = I.WATERCOLOR, width = 26f, opacity = 0.45f),
            b("vineCharcoal", "Vine Charcoal", C.CHARCOALS, ink = I.PENCIL, width = 5f,
                      effects = listOf(StrokeEffect.Sketchy(copies = 2, wobble = 0.6f))),

            // ── Elements ────────────────────────────────────────────────────
            b("rain", "Rain", C.ELEMENTS, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.DASH), spacing = 0.6f, scatter = 3.0f, perBurst = 2..3,
                                        size = 0.6f..1.4f, alpha = 0.4f..0.8f, rotationJitter = 0.05f, angle = PIF / 2f + 0.2f)),
            b("snow", "Snow", C.ELEMENTS, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.FLAKE, S.DOT), weights = listOf(0.35f, 0.65f), spacing = 0.9f, scatter = 2.8f,
                                        perBurst = 1..3, size = 0.4f..1.1f, alpha = 0.6f..1f, rotationJitter = PIF, whiteMix = 0.8f)),
            b("embers", "Embers", C.ELEMENTS, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.DOT, S.SPARKLE), weights = listOf(0.8f, 0.2f), spacing = 0.8f, scatter = 2.4f,
                                        perBurst = 1..3, size = 0.2f..0.8f, alpha = 0.5f..1f, hueJitter = 0.05f, whiteMix = 0.3f)),
            b("clouds", "Clouds", C.ELEMENTS, ink = I.MARKER, width = 30f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.5f, scatter = 0.9f, perBurst = 2..3,
                                        size = 0.8f..1.8f, alpha = 0.15f..0.35f, rotationJitter = 0f, whiteMix = 0.4f)),
            b("bubbles", "Bubbles", C.ELEMENTS, ink = I.MARKER, width = 22f,
                      stamp = StampStyle(shapes = listOf(S.RING), spacing = 1.1f, scatter = 2.0f, perBurst = 1..2,
                                        size = 0.4f..1.3f, alpha = 0.5f..0.9f)),
            b("waterDrops", "Water Drops", C.ELEMENTS, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.DROP), spacing = 1.2f, scatter = 2.0f, perBurst = 1..2,
                                        size = 0.4f..1.0f, alpha = 0.6f..0.95f, rotationJitter = 0.2f, whiteMix = 0.2f)),
            b("smoke", "Smoke", C.ELEMENTS, ink = I.MARKER, width = 30f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.4f, scatter = 1.2f, perBurst = 2..4,
                                        size = 0.6f..1.6f, alpha = 0.05f..0.15f, rotationJitter = 0f)),
            b("lightning", "Lightning", C.ELEMENTS, ink = I.PEN, width = 4f,
                      effects = listOf(StrokeEffect.Jagged(amplitude = 3f, step = 6f), StrokeEffect.Glow(spread = 2f, core = true))),

            // ── Luminance ───────────────────────────────────────────────────
            b("glowPen", "Glow Pen", C.LUMINANCE, ink = I.PEN, width = 6f,
                      effects = listOf(StrokeEffect.Glow(spread = 1.4f, core = true))),
            b("neon", "Neon", C.LUMINANCE, ink = I.MONOLINE, width = 4f,
                      effects = listOf(StrokeEffect.Glow(spread = 2.5f, core = true))),
            b("lightPen", "Light Pen", C.LUMINANCE, ink = I.MARKER, width = 10f,
                      effects = listOf(StrokeEffect.Glow(spread = 2.2f, core = true))),
            b("softGlow", "Soft Glow", C.LUMINANCE, ink = I.MARKER, width = 16f, opacity = 0.5f,
                      effects = listOf(StrokeEffect.Glow(spread = 3f, core = false))),
            b("laser", "Laser", C.LUMINANCE, ink = I.MONOLINE, width = 2f,
                      effects = listOf(StrokeEffect.Glow(spread = 4f, core = true))),
            b("starlightPen", "Starlight Pen", C.LUMINANCE, ink = I.PEN, width = 5f,
                      effects = listOf(StrokeEffect.Glow(spread = 1.6f, core = true), StrokeEffect.Sprinkle(StampStyle.STARDUST, every = 0.6f, size = 4f))),
            b("flare", "Flare", C.LUMINANCE, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.SPARKLE, S.DOT), weights = listOf(0.4f, 0.6f), spacing = 1.6f, scatter = 1.6f,
                                        perBurst = 1..2, size = 0.6f..1.6f, alpha = 0.4f..1f, rotationJitter = 0.2f, whiteMix = 0.8f)),

            // ── Industrial ──────────────────────────────────────────────────
            b("dashedLine", "Dashed Line", C.INDUSTRIAL, ink = I.MONOLINE, width = 4f,
                      effects = listOf(StrokeEffect.Dashed(dash = 2.5f, gap = 1.6f))),
            b("stitch", "Stitch", C.INDUSTRIAL, ink = I.MONOLINE, width = 3f,
                      effects = listOf(StrokeEffect.Dashed(dash = 1.4f, gap = 1.2f))),
            b("doubleLine", "Double Line", C.INDUSTRIAL, ink = I.MONOLINE, width = 6f,
                      effects = listOf(StrokeEffect.Strands(count = 2, spread = 2.5f, jitter = 0f))),
            b("railTrack", "Rail Track", C.INDUSTRIAL, ink = I.MONOLINE, width = 8f,
                      effects = listOf(StrokeEffect.Sprinkle(StampStyle(shapes = listOf(S.DASH), spacing = 0.6f, scatter = 0f, perBurst = 1..1,
                                                     size = 1f..1f, alpha = 1f..1f, rotationJitter = 0f, angle = PIF / 2f,
                                                     followDirection = true, regular = true),
                                          every = 0.8f, size = 2.4f),
                                StrokeEffect.Strands(count = 2, spread = 2.2f, jitter = 0f))),
            b("concrete", "Concrete", C.INDUSTRIAL, ink = I.MARKER, width = 28f,
                      stamp = StampStyle(shapes = listOf(S.DOT, S.SQUARE), weights = listOf(0.8f, 0.2f), spacing = 0.3f, scatter = 1.2f,
                                        perBurst = 5..8, size = 0.04f..0.14f, alpha = 0.3f..0.8f, rotationJitter = PIF,
                                        brightnessJitter = 0.3f)),
            b("rusty", "Rusty", C.INDUSTRIAL, ink = I.CRAYON, width = 14f,
                      effects = listOf(StrokeEffect.Sprinkle(grain, every = 0.3f, size = 2f))),
            b("tape", "Tape", C.INDUSTRIAL, ink = I.MARKER, width = 28f, opacity = 0.9f,
                      effects = listOf(StrokeEffect.Shadow(dx = 0.05f, dy = 0.08f, alpha = 0.2f))),

            // ── Organic ─────────────────────────────────────────────────────
            b("grass", "Grass", C.ORGANIC, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.BLADE), spacing = 0.25f, scatter = 0.5f, perBurst = 2..3,
                                        size = 0.6f..1.4f, alpha = 0.8f..1f, rotationJitter = 0.35f,
                                        hueJitter = 0.05f, brightnessJitter = 0.2f)),
            b("leaves", "Leaves", C.ORGANIC, ink = I.MARKER, width = 22f, stamp = leaves),
            b("petals", "Petals", C.ORGANIC, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.PETAL), spacing = 1.1f, scatter = 2.0f, perBurst = 1..2,
                                        size = 0.5f..1.0f, alpha = 0.75f..1f, rotationJitter = PIF, hueJitter = 0.06f,
                                        whiteMix = 0.2f)),
            b("vine", "Vine", C.ORGANIC, ink = I.PEN, width = 4f,
                      effects = listOf(StrokeEffect.Sprinkle(leaves, every = 0.6f, size = 5f))),
            b("fur", "Fur", C.ORGANIC, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.BLADE), spacing = 0.2f, scatter = 0.6f, perBurst = 2..4,
                                        size = 0.4f..0.9f, alpha = 0.6f..1f, rotationJitter = 0.5f, followDirection = true,
                                        brightnessJitter = 0.15f)),
            b("twigs", "Twigs", C.ORGANIC, ink = I.PEN, width = 5f,
                      effects = listOf(StrokeEffect.Strands(count = 3, spread = 1.5f, jitter = 0.8f), StrokeEffect.Sketchy(copies = 1, wobble = 1f))),
            b("moss", "Moss", C.ORGANIC, ink = I.MARKER, width = 24f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.3f, scatter = 1.0f, perBurst = 5..8,
                                        size = 0.05f..0.2f, alpha = 0.5f..1f, rotationJitter = 0f,
                                        hueJitter = 0.08f, brightnessJitter = 0.25f)),

            // ── Water ───────────────────────────────────────────────────────
            b("watercolor", "Watercolor", C.WATER, ink = I.WATERCOLOR, width = 24f, opacity = 0.5f),
            b("ink", "Ink Bleed", C.WATER, ink = I.WATERCOLOR, width = 12f, opacity = 0.8f),
            b("wetWash", "Wet Wash", C.WATER, ink = I.WATERCOLOR, width = 36f, opacity = 0.35f),
            b("bleed", "Bleed Edge", C.WATER, ink = I.WATERCOLOR, width = 20f, opacity = 0.6f,
                      effects = listOf(StrokeEffect.Glow(spread = 0.8f, core = false))),
            b("ripples", "Ripples", C.WATER, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.RING), spacing = 1.4f, scatter = 1.4f, perBurst = 1..2,
                                        size = 0.5f..1.5f, alpha = 0.3f..0.7f)),
            b("saltTexture", "Salt Texture", C.WATER, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 0.4f, scatter = 1.4f, perBurst = 3..6,
                                        size = 0.03f..0.1f, alpha = 0.4f..0.9f, rotationJitter = 0f, whiteMix = 0.7f)),
            b("splash", "Splash", C.WATER, ink = I.MARKER, width = 24f,
                      stamp = StampStyle(shapes = listOf(S.DROP, S.DOT), weights = listOf(0.3f, 0.7f), spacing = 0.9f, scatter = 2.4f,
                                        perBurst = 1..3, size = 0.1f..0.7f, alpha = 0.6f..1f, rotationJitter = PIF)),

            // ── Retro ───────────────────────────────────────────────────────
            b("retroOutline", "Retro Outline", C.RETRO, ink = I.MARKER, width = 22f,
                      effects = listOf(StrokeEffect.Outline())),
            b("dropShadow", "Drop Shadow", C.RETRO, ink = I.PEN, width = 10f,
                      effects = listOf(StrokeEffect.Shadow(dx = 0.4f, dy = 0.4f, alpha = 0.5f))),
            b("popDots", "Pop Dots", C.RETRO, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 1.1f, scatter = 0f, perBurst = 1..1,
                                        size = 0.55f..0.55f, alpha = 1f..1f, rotationJitter = 0f, regular = true)),
            b("comicInk", "Comic Ink", C.RETRO, ink = I.FOUNTAIN_PEN, width = 10f,
                      effects = listOf(StrokeEffect.Shadow(dx = 0.3f, dy = 0.3f, alpha = 0.9f))),
            b("pixel", "Pixel", C.RETRO, ink = I.MARKER, width = 16f,
                      stamp = StampStyle(shapes = listOf(S.SQUARE), spacing = 0.7f, scatter = 0f, perBurst = 1..1,
                                        size = 1f..1f, alpha = 1f..1f, rotationJitter = 0f, regular = true)),
            b("starburst", "Starburst", C.RETRO, ink = I.MARKER, width = 26f,
                      stamp = StampStyle(shapes = listOf(S.STAR6, S.STAR5), spacing = 1.6f, scatter = 1.4f, perBurst = 1..1,
                                        size = 0.7f..1.3f, alpha = 0.9f..1f, rotationJitter = 0.4f)),

            // ── Vintage ─────────────────────────────────────────────────────
            b("oldInk", "Old Ink", C.VINTAGE, ink = I.FOUNTAIN_PEN, width = 6f, opacity = 0.85f,
                      effects = listOf(StrokeEffect.Sketchy(copies = 1, wobble = 0.2f))),
            b("sepiaWash", "Sepia Wash", C.VINTAGE, ink = I.WATERCOLOR, width = 30f, opacity = 0.4f),
            b("fadedLine", "Faded Line", C.VINTAGE, ink = I.PENCIL, width = 6f, opacity = 0.5f,
                      effects = listOf(StrokeEffect.Strands(count = 3, spread = 0.4f, jitter = 0.6f))),
            b("distressed", "Distressed", C.VINTAGE, ink = I.CRAYON, width = 16f,
                      effects = listOf(StrokeEffect.Strands(count = 4, spread = 0.9f, jitter = 0.8f), StrokeEffect.Sprinkle(grain, every = 0.35f, size = 1.6f))),
            b("letterpress", "Letterpress", C.VINTAGE, ink = I.MARKER, width = 14f, opacity = 0.85f,
                      effects = listOf(StrokeEffect.Shadow(dx = 0.06f, dy = 0.06f, alpha = 0.2f))),

            // ── Touch-ups ───────────────────────────────────────────────────
            b("marker", "Marker", C.TOUCHUPS, ink = I.MARKER, width = 18f, opacity = 0.5f),
            b("highlighter", "Highlighter", C.TOUCHUPS, ink = I.MARKER, width = 22f, opacity = 0.35f),
            b("shine", "Shine", C.TOUCHUPS, ink = I.MARKER, width = 18f,
                      stamp = StampStyle(shapes = listOf(S.SPARKLE), spacing = 2.0f, scatter = 0.8f, perBurst = 1..1,
                                        size = 0.6f..1.2f, alpha = 0.85f..1f, rotationJitter = 0.2f, whiteMix = 1f)),
            b("highlightDot", "Highlight Dot", C.TOUCHUPS, ink = I.MARKER, width = 14f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 2.4f, scatter = 0.3f, perBurst = 1..1,
                                        size = 0.3f..0.5f, alpha = 0.9f..1f, rotationJitter = 0f, whiteMix = 1f)),
            b("glossLine", "Gloss Line", C.TOUCHUPS, ink = I.MONOLINE, width = 3f,
                      effects = listOf(StrokeEffect.Glow(spread = 1f, core = true))),
            b("freckles", "Freckles", C.TOUCHUPS, ink = I.MARKER, width = 20f,
                      stamp = StampStyle(shapes = listOf(S.DOT), spacing = 1.0f, scatter = 1.6f, perBurst = 1..2,
                                        size = 0.06f..0.16f, alpha = 0.4f..0.8f, rotationJitter = 0f, brightnessJitter = 0.2f)),
            b("blush", "Blush", C.TOUCHUPS, ink = I.WATERCOLOR, width = 36f, opacity = 0.2f),
        )

        private val byId: Map<String, BrushType> = library.associateBy { it.id }

        val entries: List<BrushType> get() = library

        val PEN: BrushType = byId.getValue("pen")
        val PENCIL: BrushType = byId.getValue("pencil")
        val MONOLINE: BrushType = byId.getValue("monoline")
        val STARDUST: BrushType = byId.getValue("stardust")

        /** Look up by library id, or by a 1.0 enum name; null when unknown. */
        fun fromId(id: String): BrushType? = byId[id] ?: LEGACY_IDS[id]?.let { byId[it] }

        fun brushes(category: Category): List<BrushType> = library.filter { it.category == category }
    }
}

/** Persists a brush as its stable id; reads ids and 1.0 enum names (unknown -> pen). */
object BrushTypeSerializer : KSerializer<BrushType> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.sketchbook.app.BrushType", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: BrushType) = encoder.encodeString(value.id)

    override fun deserialize(decoder: Decoder): BrushType =
        BrushType.fromId(decoder.decodeString()) ?: BrushType.PEN
}
