package com.sketchbook.app.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.sketchbook.app.model.Layer
import com.sketchbook.app.model.LayerBlendMode
import com.sketchbook.app.model.Page
import com.sketchbook.app.model.SketchDocument
import com.sketchbook.app.model.TemplateKind
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * "Moonlit Night": an original night-sky illustration (deep navy sky, layered
 * scalloped clouds, a glowing crescent moon and glowing stars), painted
 * procedurally so it is resolution-independent. Used as a page template (full
 * colour or line-art outline) and as a ready-made layered sketch in the gallery
 * (Sky / Clouds / Moon / Stars). Everything is seeded, so the same picture is
 * produced every time. A native port of the iOS NightScene.
 */
object NightScene {

    enum class Part { SKY, CLOUDS, MOON, STARS }

    private val NAVY = rgb(0.05f, 0.10f, 0.36f)
    private const val WHITE = Color.WHITE

    /** One cloud band: a scalloped edge along a path; the area left/below is filled. */
    private class Band(
        val path: List<Pair<Float, Float>>,   // unit coordinates (0..1 of width / height)
        val radius: Float,                    // scallop radius, x canvas width
        val color: Int,
        val mottle: Float,                    // texture strength
        val seed: Long,
    )

    private val backBand = Band(
        listOf(0.52f to -0.06f, 0.50f to 0.12f, 0.53f to 0.30f, 0.60f to 0.46f, 0.71f to 0.57f,
            0.84f to 0.61f, 0.95f to 0.58f, 1.06f to 0.55f),
        0.05f, rgb(0.20f, 0.36f, 0.70f), 0.5f, 11,
    )

    private val cloudBands = listOf(
        Band(listOf(0.38f to -0.06f, 0.41f to 0.10f, 0.38f to 0.27f, 0.41f to 0.44f, 0.48f to 0.61f,
            0.60f to 0.71f, 0.75f to 0.75f, 0.90f to 0.73f, 1.06f to 0.71f),
            0.06f, rgb(0.47f, 0.62f, 0.86f), 1f, 21),
        Band(listOf(0.13f to -0.06f, 0.21f to 0.10f, 0.23f to 0.30f, 0.30f to 0.50f, 0.38f to 0.69f,
            0.51f to 0.81f, 0.70f to 0.87f, 0.88f to 0.88f, 1.06f to 0.86f),
            0.07f, rgb(0.62f, 0.76f, 0.93f), 0.9f, 31),
        Band(listOf(-0.06f to 0.16f, 0.07f to 0.31f, 0.12f to 0.50f, 0.20f to 0.68f, 0.31f to 0.85f,
            0.46f to 0.95f, 0.62f to 1.06f),
            0.075f, rgb(0.76f, 0.86f, 0.97f), 0.7f, 41),
    )

    // ---------------------------------------------------------------- Public

    private val lock = Any()
    private var compositeCache: Pair<String, Bitmap>? = null
    private var outlineCache: Pair<String, Bitmap>? = null

    /** The template image for [kind] at w x h (cached), or null for other templates. */
    fun template(kind: TemplateKind, w: Int, h: Int): Bitmap? = when (kind) {
        TemplateKind.MOONLIT_NIGHT -> composite(w, h)
        TemplateKind.MOONLIT_NIGHT_OUTLINE -> outline(w, h)
        else -> null
    }

    /** The whole picture flattened (template background). */
    fun composite(w: Int, h: Int): Bitmap = synchronized(lock) {
        val key = "${w}x$h"
        compositeCache?.let { (k, b) -> if (k == key && !b.isRecycled) return b }
        render(w, h) { c -> Part.entries.forEach { draw(it, c, w.toFloat(), h.toFloat()) } }
            .also { compositeCache = key to it }
    }

    /** Light line-art version to paint over. */
    fun outline(w: Int, h: Int): Bitmap = synchronized(lock) {
        val key = "${w}x$h"
        outlineCache?.let { (k, b) -> if (k == key && !b.isRecycled) return b }
        render(w, h) { c -> drawOutline(c, w.toFloat(), h.toFloat()) }
            .also { outlineCache = key to it }
    }

    /** One part on a transparent background (for the layered gallery sketch). */
    fun image(part: Part, w: Int, h: Int): Bitmap = render(w, h) { c -> draw(part, c, w.toFloat(), h.toFloat()) }

    /** A layered starter sketch for the gallery: Sky / Clouds / Moon / Stars (Screen) / Layer 5. */
    fun makeDocument(): SketchDocument {
        val w = 2048; val h = 1536
        fun layer(name: String, part: Part, blend: LayerBlendMode = LayerBlendMode.NORMAL): Layer {
            val bmp = image(part, w, h)
            val b64 = LayerCompositor.encodePng(bmp)
            bmp.recycle()
            return Layer(name = name, imageBase64 = b64, blendMode = blend)
        }
        val layers = listOf(
            layer("Sky", Part.SKY),
            layer("Clouds", Part.CLOUDS),
            layer("Moon", Part.MOON),
            layer("Stars", Part.STARS, LayerBlendMode.SCREEN),
            Layer(name = "Layer 5"),
        )
        val doc = SketchDocument(
            title = "Moonlit Night",
            template = TemplateKind.BLANK,
            canvasWidth = w.toFloat(),
            canvasHeight = h.toFloat(),
            backgroundHex = "#0D1A5C",
            pages = listOf(Page(layers = layers, activeLayerIndex = layers.size - 1)),
        )
        return doc.copy(thumbnailBase64 = runCatching { LayerCompositor.thumbnailBase64(doc) }.getOrNull())
    }

    // ---------------------------------------------------------------- Rendering

    private inline fun render(w: Int, h: Int, body: (Canvas) -> Unit): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        body(Canvas(bmp))
        return bmp
    }

    private fun draw(part: Part, c: Canvas, w: Float, h: Float) {
        when (part) {
            Part.SKY -> {
                c.drawColor(NAVY)
                // Subtle radial lift behind where the moon sits.
                radial(c, w * 0.66f, h * 0.38f, h * 0.75f, withAlpha(rgb(0.12f, 0.2f, 0.5f), 0.6f))
                drawBand(backBand, c, w, h)
            }
            Part.CLOUDS -> cloudBands.forEach { drawBand(it, c, w, h) }
            Part.MOON -> drawMoon(c, w, h)
            Part.STARS -> drawStars(c, w, h)
        }
    }

    // ---------------------------------------------------------------- Clouds

    private class BandGeometry(val shape: Path, val circles: List<FloatArray>)  // x, y, r

    private fun bandGeometry(band: Band, w: Float, h: Float): BandGeometry {
        val rng = SeededRandom(band.seed)
        val pts = band.path.map { (x, y) -> x * w to y * h }
        val r = band.radius * w
        val circles = ArrayList<FloatArray>()
        for (i in 1 until pts.size) {
            val (ax, ay) = pts[i - 1]; val (bx, by) = pts[i]
            val len = hypot(bx - ax, by - ay)
            val n = max((len / (r * 1.25f)).toInt(), 1)
            for (k in 0 until n) {
                val t = k.toFloat() / n
                val rr = r * (0.85f + rng.nextFloat() * 0.35f)
                circles += floatArrayOf(ax + (bx - ax) * t, ay + (by - ay) * t, rr)
            }
        }
        val poly = Path().apply {
            moveTo(pts[0].first, pts[0].second)
            pts.drop(1).forEach { (x, y) -> lineTo(x, y) }
            lineTo(w * 1.1f, h * 1.1f)
            lineTo(-w * 0.1f, h * 1.1f)
            lineTo(-w * 0.1f, -h * 0.1f)
            close()
        }
        val discs = Path()
        circles.forEach { discs.addCircle(it[0], it[1], it[2], Path.Direction.CW) }
        val shape = Path()
        shape.op(poly, discs, Path.Op.UNION)
        return BandGeometry(shape, circles)
    }

    private fun drawBand(band: Band, c: Canvas, w: Float, h: Float) {
        val geo = bandGeometry(band, w, h)
        val rng = SeededRandom(band.seed + 99)
        val unit = w / 2048f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        // Soft drop shadow separates the band from the one behind it.
        fill.color = band.color
        fill.setShadowLayer(40f * unit, 10f * unit, 6f * unit, withAlpha(NAVY, 0.45f))
        c.drawPath(geo.shape, fill)
        fill.clearShadowLayer()

        // Mottled watercolour texture, clipped to the band.
        c.save()
        c.clipPath(geo.shape)
        val bounds = RectF().also { geo.shape.computeBounds(it, true) }
        if (!bounds.intersect(0f, 0f, w, h)) bounds.setEmpty()
        val blobs = (140 * band.mottle).toInt()
        repeat(blobs) {
            val cx = bounds.left + rng.nextFloat() * bounds.width()
            val cy = bounds.top + rng.nextFloat() * bounds.height()
            val radius = (20f + rng.nextFloat() * 140f) * unit
            val darker = rng.nextFloat() < 0.55f
            val tone = if (darker) ColorMath.mix(band.color, NAVY, 0.35f) else ColorMath.mix(band.color, WHITE, 0.35f)
            radial(c, cx, cy, radius, withAlpha(tone, (0.12f + rng.nextFloat() * 0.22f) * band.mottle))
        }
        // Fine speckle grain.
        repeat((5000 * band.mottle).toInt()) {
            val x = bounds.left + rng.nextFloat() * bounds.width()
            val y = bounds.top + rng.nextFloat() * bounds.height()
            val d = (0.8f + rng.nextFloat() * 1.8f) * unit
            val tone = if (rng.nextFloat() < 0.5f) ColorMath.mix(band.color, NAVY, 0.4f)
            else ColorMath.mix(band.color, WHITE, 0.4f)
            fill.color = withAlpha(tone, 0.12f + rng.nextFloat() * 0.25f)
            c.drawOval(x, y, x + d, y + d, fill)
        }
        c.restore()

        // Fuzzy, dry-brush edge around every scallop.
        fill.color = withAlpha(band.color, 0.7f)
        for (circle in geo.circles) {
            val cx = circle[0]; val cy = circle[1]; val r = circle[2]
            repeat(70) {
                val a = rng.nextFloat() * 2f * Math.PI.toFloat()
                val rr = r + (rng.nextFloat() * 7f - 2f) * unit
                val d = (1f + rng.nextFloat() * 2.2f) * unit
                val x = cx + cos(a) * rr - d / 2f; val y = cy + sin(a) * rr - d / 2f
                c.drawOval(x, y, x + d, y + d, fill)
            }
        }
    }

    // ---------------------------------------------------------------- Moon

    /** (disk cx, cy, R) and (cutter cx, cy, r). */
    private fun moonGeometry(w: Float, h: Float): Pair<FloatArray, FloatArray> {
        val big = h * 0.21f
        val cx = w * 0.66f; val cy = h * 0.38f
        return floatArrayOf(cx, cy, big) to floatArrayOf(cx + big * 0.40f, cy - big * 0.30f, big * 0.86f)
    }

    private fun drawMoon(c: Canvas, w: Float, h: Float) {
        val (disk, cutter) = moonGeometry(w, h)
        val unit = w / 2048f
        val r = disk[2]
        // Big soft glow.
        radial(c, disk[0] - r * 0.2f, disk[1] + r * 0.2f, r * 2.1f, withAlpha(WHITE, 0.45f))

        // Crescent = disk minus cutter.
        c.save()
        c.clipOutPath(Path().apply { addCircle(cutter[0], cutter[1], cutter[2], Path.Direction.CW) })
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = rgb(0.97f, 0.98f, 1f)
            setShadowLayer(50f * unit, 0f, 0f, withAlpha(WHITE, 0.9f))
        }
        c.drawCircle(disk[0], disk[1], r, fill)
        fill.clearShadowLayer()
        // Fuzzy rim.
        val rng = SeededRandom(77)
        fill.color = withAlpha(WHITE, 0.85f)
        repeat(900) {
            val a = rng.nextFloat() * 2f * Math.PI.toFloat()
            val rr = r + (rng.nextFloat() * 6f - 2f) * unit
            val d = (1f + rng.nextFloat() * 2f) * unit
            val x = disk[0] + cos(a) * rr - d / 2f; val y = disk[1] + sin(a) * rr - d / 2f
            c.drawOval(x, y, x + d, y + d, fill)
        }
        c.restore()
    }

    // ---------------------------------------------------------------- Stars

    private fun starPositions(w: Float, h: Float): List<Triple<Float, Float, Float>> {
        val rng = SeededRandom(5)
        val (disk, _) = moonGeometry(w, h)
        val keepOut = disk[2] * 1.15f
        val out = ArrayList<Triple<Float, Float, Float>>()
        while (out.size < 30) {
            val x = (0.03f + rng.nextFloat() * 0.94f) * w
            val y = (0.04f + rng.nextFloat() * 0.9f) * h
            if (x in disk[0] - keepOut..disk[0] + keepOut && y in disk[1] - keepOut..disk[1] + keepOut) continue
            out += Triple(x, y, 0.6f + rng.nextFloat() * 0.6f)
        }
        return out
    }

    private fun drawStars(c: Canvas, w: Float, h: Float) {
        val unit = w / 2048f
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = WHITE }
        val ray = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(WHITE, 0.5f)
            strokeWidth = 1.4f * unit
            strokeCap = Paint.Cap.ROUND
        }
        for ((x, y, k) in starPositions(w, h)) {
            radial(c, x, y, 34f * k * unit, withAlpha(WHITE, 0.55f))
            radial(c, x, y, 12f * k * unit, withAlpha(WHITE, 0.9f))
            c.drawCircle(x, y, 3f * k * unit, dot)
            // Faint four-point twinkle.
            val l = 26f * k * unit
            c.drawLine(x - l, y, x + l, y, ray)
            c.drawLine(x, y - l, x, y + l, ray)
        }
    }

    // ---------------------------------------------------------------- Outline

    private fun drawOutline(c: Canvas, w: Float, h: Float) {
        val unit = w / 2048f
        val lw = 3f * unit
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(rgb(0.35f, 0.47f, 0.68f), 0.7f)
            strokeJoin = Paint.Join.ROUND
            strokeWidth = lw * 2f
        }
        val paper = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = WHITE }
        c.drawColor(WHITE)

        // Bands back to front: stroke, then fill white so only the outer scalloped edge stays.
        for (band in listOf(backBand) + cloudBands) {
            val geo = bandGeometry(band, w, h)
            c.drawPath(geo.shape, ink)
            c.drawPath(geo.shape, paper)
        }

        // Crescent moon.
        val (disk, cutter) = moonGeometry(w, h)
        c.drawCircle(disk[0], disk[1], disk[2], ink)
        c.drawCircle(disk[0], disk[1], disk[2], paper)
        c.save()
        c.clipPath(Path().apply { addCircle(disk[0], disk[1], disk[2] + lw, Path.Direction.CW) })
        c.drawCircle(cutter[0], cutter[1], cutter[2], ink)
        c.drawCircle(cutter[0], cutter[1], cutter[2] - lw, paper)
        c.restore()

        // Stars as small five-point outlines.
        ink.strokeWidth = lw
        for ((x, y, k) in starPositions(w, h)) {
            val r = 16f * k * unit
            val path = Path()
            for (i in 0 until 10) {
                val rr = if (i % 2 == 0) r else r * 0.42f
                val a = i * Math.PI.toFloat() / 5f - Math.PI.toFloat() / 2f
                val px = x + rr * cos(a); val py = y + rr * sin(a)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            c.drawPath(path, ink)
        }
    }

    // ---------------------------------------------------------------- Helpers

    private fun rgb(r: Float, g: Float, b: Float): Int =
        Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())

    private fun withAlpha(c: Int, a: Float): Int = ColorMath.withAlpha(c, a.coerceIn(0f, 1f))

    /** Soft radial dab: [inner] at the centre fading to transparent. */
    private fun radial(c: Canvas, x: Float, y: Float, radius: Float, inner: Int) {
        if (radius <= 0f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x, y, radius, inner, inner and 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        c.drawCircle(x, y, radius, p)
    }
}
