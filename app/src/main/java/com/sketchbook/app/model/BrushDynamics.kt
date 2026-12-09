package com.sketchbook.app.model

/**
 * How a brush responds to the hand, modelled on Procreate's Brush Studio (Max/Min
 * Size, Pressure -> Size/Opacity, Speed -> Size, Jitter, Taper). Brushes that share
 * an ink model differ through these, so e.g. a Gel Pen (bold, even) no longer looks
 * like a Brush Pen (hairline-to-bold). Same values as the iOS app (1.8).
 */
data class BrushDynamics(
    /** The brush's own size limits in canvas units: the size slider maps onto this. */
    val sizeRange: ClosedFloatingPointRange<Float>? = null,
    /** Pressure -> Size, 0 = uniform width ... 1 = hairline at light pressure. */
    val pressureSize: Float = 0.3f,
    /** Pressure -> Opacity, 0 = none ... 1 = faint at light pressure. */
    val pressureOpacity: Float = 0f,
    /** Speed -> Size: + = thinner the faster you draw, - = thinner when slow. */
    val speedSize: Float = 0f,
    /** Random, smoothly varying size along the stroke. */
    val sizeJitter: Float = 0f,
    /** Pressure taper at both ends, 0..1. */
    val taper: Float = 0.1f,
) {
    companion object {
        fun forCategory(c: BrushType.Category): BrushDynamics = when (c) {
            BrushType.Category.SKETCHING ->
                BrushDynamics(pressureSize = 0.35f, pressureOpacity = 0.35f, sizeJitter = 0.1f, taper = 0.12f)
            BrushType.Category.INKING -> BrushDynamics(pressureSize = 0.6f, taper = 0.35f)
            BrushType.Category.DRAWING -> BrushDynamics(pressureSize = 0.15f, pressureOpacity = 0.2f, taper = 0.05f)
            BrushType.Category.PAINTING ->
                BrushDynamics(pressureSize = 0.5f, pressureOpacity = 0.3f, speedSize = 0.2f, sizeJitter = 0.12f, taper = 0.25f)
            BrushType.Category.ARTISTIC -> BrushDynamics(pressureSize = 0.3f, pressureOpacity = 0.45f, taper = 0.1f)
            BrushType.Category.CALLIGRAPHY -> BrushDynamics(pressureSize = 0.85f, speedSize = 0.3f, taper = 0.4f)
            BrushType.Category.AIRBRUSHING -> BrushDynamics(pressureSize = 0.2f, pressureOpacity = 0.8f, taper = 0.2f)
            BrushType.Category.CHARCOALS ->
                BrushDynamics(pressureSize = 0.3f, pressureOpacity = 0.55f, sizeJitter = 0.18f, taper = 0.1f)
            BrushType.Category.WATER -> BrushDynamics(pressureSize = 0.4f, pressureOpacity = 0.45f, taper = 0.2f)
            BrushType.Category.LUMINANCE -> BrushDynamics(pressureSize = 0.2f, taper = 0.2f)
            BrushType.Category.INDUSTRIAL -> BrushDynamics(pressureSize = 0f, taper = 0f)
            else -> BrushDynamics()
        }

        /** Brushes that differ from their category's defaults, keyed by persisted id. */
        val OVERRIDES: Map<String, BrushDynamics> = mapOf(
            // Inking: six distinct pens.
            "pen" to BrushDynamics(sizeRange = 1f..14f, pressureSize = 0.7f, taper = 0.45f),
            "fountain" to BrushDynamics(sizeRange = 2f..18f, pressureSize = 0.2f, taper = 0.15f),
            "monoline" to BrushDynamics(sizeRange = 1.5f..14f, pressureSize = 0f, taper = 0f),
            "technical" to BrushDynamics(sizeRange = 0.5f..4f, pressureSize = 0.08f, taper = 0f),
            "gel" to BrushDynamics(sizeRange = 2.5f..18f, pressureSize = 0.12f, taper = 0.03f),
            "brushPen" to BrushDynamics(sizeRange = 2f..30f, pressureSize = 0.95f, speedSize = 0.55f, taper = 0.7f),
            "dryInk" to BrushDynamics(sizeRange = 2f..20f, pressureSize = 0.5f, sizeJitter = 0.25f, taper = 0.2f),
            "thickLiner" to BrushDynamics(sizeRange = 6f..40f, pressureSize = 0.3f, taper = 0.15f),
            "mappingPen" to BrushDynamics(sizeRange = 0.8f..8f, pressureSize = 0.75f, taper = 0.4f),
            "dottedLiner" to BrushDynamics(pressureSize = 0f, taper = 0f),
            // Drawing.
            "ballpoint" to BrushDynamics(sizeRange = 0.8f..4f, pressureSize = 0.05f, pressureOpacity = 0.6f, taper = 0f),
            "fineliner" to BrushDynamics(sizeRange = 0.6f..5f, pressureSize = 0f, taper = 0f),
            "gelRoller" to BrushDynamics(sizeRange = 1.5f..8f, pressureSize = 0.1f, taper = 0.03f),
            "feltTip" to BrushDynamics(pressureSize = 0.05f, pressureOpacity = 0.15f, taper = 0f),
            "permanentMarker" to BrushDynamics(pressureSize = 0f, taper = 0f),
            "brushMarker" to BrushDynamics(pressureSize = 0.8f, speedSize = 0.3f, taper = 0.4f),
            // Sketching: the graphite pencil behind the 2H..6B grades.
            "pencil" to BrushDynamics(sizeRange = 0.8f..16f, pressureSize = 0.25f, pressureOpacity = 0.15f,
                sizeJitter = 0.04f, taper = 0.08f),
            "hardLead" to BrushDynamics(pressureSize = 0.1f, pressureOpacity = 0.5f, taper = 0.05f),
            "softGraphite" to BrushDynamics(pressureSize = 0.45f, pressureOpacity = 0.35f, sizeJitter = 0.12f, taper = 0.15f),
            "construction" to BrushDynamics(pressureSize = 0f, taper = 0f),
            // Calligraphy.
            "copperplate" to BrushDynamics(pressureSize = 0.95f, speedSize = 0.2f, taper = 0.5f),
            "monoScript" to BrushDynamics(pressureSize = 0f, taper = 0.05f),
            // Luminance: light lines stay even.
            "neon" to BrushDynamics(pressureSize = 0f, taper = 0.05f),
            "laser" to BrushDynamics(pressureSize = 0f, taper = 0f),
            "glossLine" to BrushDynamics(pressureSize = 0.1f, taper = 0.3f),
            // Touch-ups.
            "marker" to BrushDynamics(pressureSize = 0f, pressureOpacity = 0.2f, taper = 0f),
            "highlighter" to BrushDynamics(pressureSize = 0f, taper = 0f),
        )

        fun of(brush: BrushType): BrushDynamics = OVERRIDES[brush.id] ?: forCategory(brush.category)
    }
}
