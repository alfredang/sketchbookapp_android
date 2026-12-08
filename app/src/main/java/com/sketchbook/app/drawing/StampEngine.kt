package com.sketchbook.app.drawing

import com.sketchbook.app.model.PIF
import com.sketchbook.app.model.StampShape
import com.sketchbook.app.model.StampStyle
import com.sketchbook.app.model.StrokePoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** One scattered particle, in canvas coordinates. [bend] curves grass blades. */
data class Particle(
    val shape: StampShape,
    val x: Float,
    val y: Float,
    val size: Float,
    val rotation: Float,
    val argb: Int,
    val bend: Float = 0f,
)

/** Drawing primitives a particle is made of (canvas coordinates). */
sealed class Prim {
    abstract val argb: Int
    /** Closed filled polygon, flattened x,y pairs. */
    class Poly(val pts: FloatArray, override val argb: Int) : Prim()
    class Circle(val x: Float, val y: Float, val r: Float, override val argb: Int) : Prim()
    class Ring(val x: Float, val y: Float, val r: Float, val width: Float, override val argb: Int) : Prim()
    /** Straight bar with flat (butt) ends. */
    class Bar(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float,
              override val argb: Int) : Prim()
}

/**
 * The particle ("stamp") brush engine, a native port of the iOS StampEngine.
 * Everything is generated from the stroke's points and its seed, so the live
 * preview, the committed stroke and every later re-render are identical.
 *
 * Visibility rule (learned on iOS): particles that are too small or too thin
 * vanish, so every particle has a real minimum size, dots a minimum diameter
 * and line-like particles are at least [MIN_LINE_WIDTH] px wide.
 */
object StampEngine {

    /** Hard cap so one long scrub can't produce an unmanageable stroke. */
    const val MAX_PARTICLES = 400

    const val MIN_DOT_DIAMETER = 3f
    const val MIN_LINE_WIDTH = 2f

    /** Minimum particle size for a brush of [brushSize] canvas px. */
    fun minParticleSize(brushSize: Float): Float = max(3f, brushSize * 0.035f)

    /**
     * Particles for a stamp-brush drag through [points]: a burst every
     * `spacing x brushSize` along the path (the live-brush algorithm).
     */
    fun scatterAlong(
        points: List<StrokePoint>, style: StampStyle, brushSize: Float, argb: Int, seed: Long,
    ): List<Particle> {
        if (points.isEmpty()) return emptyList()
        val rnd = Random(seed)
        val out = ArrayList<Particle>()
        var prevX = Float.NaN
        var prevY = Float.NaN
        for (p in points) {
            if (out.size >= MAX_PARTICLES) break
            val new = if (prevX.isNaN()) {
                burst(style, p.x, p.y, 0f, brushSize, argb, rnd)
            } else {
                scatter(style, prevX, prevY, p.x, p.y, brushSize, argb, rnd)
            }
            // Like iOS: only advance once a burst was emitted.
            if (new.isNotEmpty() || prevX.isNaN()) { prevX = p.x; prevY = p.y }
            out += new
        }
        return if (out.size > MAX_PARTICLES) out.subList(0, MAX_PARTICLES) else out
    }

    private fun scatter(
        style: StampStyle, px: Float, py: Float, x: Float, y: Float,
        brushSize: Float, argb: Int, rnd: Random,
    ): List<Particle> {
        val spacing = max(brushSize * style.spacing, if (style.regular) 3f else 6f)
        val dist = hypot(x - px, y - py)
        if (dist < spacing) return emptyList()
        val direction = atan2(y - py, x - px)
        val steps = min((dist / spacing).toInt(), 12).coerceAtLeast(1)
        val out = ArrayList<Particle>()
        for (s in 1..steps) {
            val f = s.toFloat() / steps
            out += burst(style, px + (x - px) * f, py + (y - py) * f, direction, brushSize, argb, rnd)
        }
        return out
    }

    /** Particles along an existing line (trail brushes sprinkle beside the ink). */
    fun along(
        points: List<StrokePoint>, style: StampStyle, brushSize: Float, argb: Int,
        every: Float, rnd: Random,
    ): List<Particle> {
        if (points.isEmpty()) return emptyList()
        val first = points.first()
        val out = ArrayList(burst(style, first.x, first.y, 0f, brushSize, argb, rnd))
        var travelled = 0f
        val gap = max(brushSize * every, 6f)
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            travelled += hypot(b.x - a.x, b.y - a.y)
            if (travelled >= gap) {
                travelled = 0f
                out += burst(style, b.x, b.y, atan2(b.y - a.y, b.x - a.x), brushSize, argb, rnd)
            }
            if (out.size >= MAX_PARTICLES) break
        }
        return out
    }

    private fun burst(
        style: StampStyle, x: Float, y: Float, direction: Float,
        brushSize: Float, argb: Int, rnd: Random,
    ): List<Particle> {
        val count = if (style.regular) 1 else style.perBurst.first +
            rnd.nextInt(style.perBurst.last - style.perBurst.first + 1)
        val minSize = minParticleSize(brushSize)
        return List(count) {
            val shape = pick(style, rnd)
            var cx = x; var cy = y
            if (!style.regular) {
                val a = rnd.nextFloat() * 2f * PIF
                val r = brushSize * style.scatter * (0.15f + rnd.nextFloat() * 0.85f)
                cx = x + r * cos(a); cy = y + r * sin(a)
            }
            var size = brushSize * lerp(style.size.start, style.size.endInclusive, rnd.nextFloat())
            if (shape == StampShape.DOT && style.shapes.size > 1) size *= 0.18f
            val base = (if (style.followDirection) direction else 0f) + (style.angle ?: 0f)
            val jitter = if (style.rotationJitter > 0f)
                (rnd.nextFloat() * 2f - 1f) * style.rotationJitter else 0f
            val bend = (rnd.nextFloat() * 2f - 1f) * 0.35f
            Particle(shape, cx, cy, max(size, minSize), base + jitter, vary(argb, style, rnd), bend)
        }
    }

    private fun pick(style: StampStyle, rnd: Random): StampShape {
        if (style.shapes.size <= 1) return style.shapes.firstOrNull() ?: StampShape.DOT
        val w = if (style.weights.size == style.shapes.size) style.weights
        else List(style.shapes.size) { 1f }
        var roll = rnd.nextFloat() * w.sum()
        for (i in w.indices) {
            if (roll < w[i]) return style.shapes[i]
            roll -= w[i]
        }
        return style.shapes.last()
    }

    /** Per-particle colour: hue/brightness jitter, white highlights, alpha. */
    private fun vary(argb: Int, style: StampStyle, rnd: Random): Int {
        val hsb = ColorMath.toHsb(argb)
        var h = hsb[0]; var s = hsb[1]; var v = hsb[2]
        val a = hsb[3]
        if (style.hueJitter > 0f) {
            h = ((h + (rnd.nextFloat() * 2f - 1f) * style.hueJitter) % 1f + 1f) % 1f
            // Rainbow brushes must stay colourful even when the ink is black/grey.
            if (style.hueJitter >= 0.5f) { s = max(s, 0.75f); v = max(v, 0.9f) }
        }
        if (style.brightnessJitter > 0f) {
            v = (v + (rnd.nextFloat() * 2f - 1f) * style.brightnessJitter).coerceIn(0f, 1f)
        }
        var out = ColorMath.fromHsb(h, s, v, 1f)
        if (style.whiteMix > 0f) out = ColorMath.mix(out, WHITE, rnd.nextFloat() * style.whiteMix)
        return ColorMath.withAlpha(out, a * lerp(style.alpha.start, style.alpha.endInclusive, rnd.nextFloat()))
    }

    // ---------------------------------------------------------------- Geometry

    /** The primitives that draw particle [p]. */
    fun primitives(p: Particle): List<Prim> {
        val s = p.size
        return when (p.shape) {
            StampShape.DOT -> listOf(Prim.Circle(p.x, p.y, max(s, MIN_DOT_DIAMETER) / 2f, p.argb))
            StampShape.RING -> {
                val r = s * 0.45f
                listOf(
                    Prim.Ring(p.x, p.y, r, max(s * 0.1f, MIN_LINE_WIDTH), p.argb),
                    // Specular highlight dot.
                    Prim.Circle(p.x - r * 0.45f, p.y - r * 0.45f, max(s * 0.08f, MIN_DOT_DIAMETER / 2f), p.argb),
                )
            }
            StampShape.BLADE -> listOf(Prim.Poly(blade(p), p.argb))
            StampShape.FLOWER -> {
                val out = ArrayList<Prim>()
                for (i in 0 until 5) {
                    val a = p.rotation + i * 2f * PIF / 5f
                    val petal = p.copy(
                        shape = StampShape.PETAL,
                        x = p.x + cos(a) * s * 0.28f, y = p.y + sin(a) * s * 0.28f,
                        size = s * 0.55f, rotation = a,
                    )
                    out += Prim.Poly(outline(petal)!!, p.argb)
                }
                out += Prim.Circle(p.x, p.y, max(s * 0.11f, MIN_DOT_DIAMETER / 2f),
                    ColorMath.mix(p.argb, WHITE, 0.6f))
                out
            }
            StampShape.DASH, StampShape.CROSS -> rays(p).map { (cx, cy, len, ang, w) ->
                val dx = cos(ang) * len / 2f; val dy = sin(ang) * len / 2f
                Prim.Bar(cx - dx, cy - dy, cx + dx, cy + dy, max(w, MIN_LINE_WIDTH), p.argb)
            }
            else -> outline(p)?.let { listOf(Prim.Poly(it, p.argb)) }
                ?: rays(p).map { (cx, cy, len, ang, w) -> Prim.Poly(spike(cx, cy, len, ang, w), p.argb) }
        }
    }

    /** Closed outline for the filled shapes; null for shapes built from rays. */
    fun outline(p: Particle): FloatArray? {
        val s = p.size
        val local: List<Pair<Float, Float>> = when (p.shape) {
            StampShape.STAR5 -> List(10) { i ->
                val r = (if (i % 2 == 0) 0.5f else 0.2f) * s
                val a = i * PIF / 5f - PIF / 2f
                r * cos(a) to r * sin(a)
            }
            StampShape.HEART -> List(28) { i ->
                val t = i / 28f * 2f * PIF
                val x = 16f * sin(t).pow(3)
                val y = -(13f * cos(t) - 5f * cos(2 * t) - 2f * cos(3 * t) - cos(4 * t))
                x / 34f * s to y / 34f * s
            }
            StampShape.PETAL -> ellipse(s * 0.5f, s * 0.22f, 18)
            StampShape.LEAF -> List(20) { i ->
                // Almond: two arcs meeting at pointed tips.
                val t = i / 20f * 2f * PIF
                s * 0.5f * cos(t) to s * 0.24f * sin(t) * sqrt(abs(sin(t)))
            }
            StampShape.SQUARE -> {
                val h = s * 0.35f
                listOf(-h to -h, h to -h, h to h, -h to h)
            }
            StampShape.TRIANGLE -> List(3) { i ->
                val a = i * 2f * PIF / 3f - PIF / 2f
                s * 0.45f * cos(a) to s * 0.45f * sin(a)
            }
            StampShape.DROP -> List(22) { i ->
                // Teardrop pointing up at rotation 0.
                val t = i / 22f * 2f * PIF
                val r = s * 0.3f
                r * sin(t) * (1 - cos(t)) * 0.7f to -r * cos(t) * 1.3f
            }
            else -> return null
        }
        val c = cos(p.rotation); val sn = sin(p.rotation)
        val out = FloatArray(local.size * 2)
        local.forEachIndexed { i, (lx, ly) ->
            out[i * 2] = p.x + lx * c - ly * sn
            out[i * 2 + 1] = p.y + lx * sn + ly * c
        }
        return out
    }

    private fun ellipse(rx: Float, ry: Float, n: Int) = List(n) { i ->
        val t = i.toFloat() / n * 2f * PIF
        rx * cos(t) to ry * sin(t)
    }

    /** A ray through a centre: (cx, cy, length, angle, maxWidth). */
    data class Ray(val cx: Float, val cy: Float, val length: Float, val angle: Float, val width: Float)

    fun rays(p: Particle): List<Ray> {
        val s = p.size; val r = p.rotation
        return when (p.shape) {
            StampShape.SPARKLE -> listOf(Ray(p.x, p.y, s, r + PIF / 2f, s * 0.22f), Ray(p.x, p.y, s * 0.7f, r, s * 0.18f))
            StampShape.STAR6 -> List(3) { Ray(p.x, p.y, s, r + it * PIF / 3f, s * 0.16f) }
            StampShape.FLAKE -> {
                val out = MutableList(3) { Ray(p.x, p.y, s, r + it * PIF / 3f, max(s * 0.12f, 1.8f)) }
                // Little V branches on each of the six arms.
                for (i in 0 until 6) {
                    val a = r + i * PIF / 3f
                    val mx = p.x + cos(a) * s * 0.28f; val my = p.y + sin(a) * s * 0.28f
                    out += Ray(mx, my, s * 0.28f, a + PIF / 3f, max(s * 0.09f, 1.5f))
                    out += Ray(mx, my, s * 0.28f, a - PIF / 3f, max(s * 0.09f, 1.5f))
                }
                out
            }
            StampShape.DASH -> listOf(Ray(p.x, p.y, s, r, max(s * 0.16f, 2f)))
            StampShape.CROSS -> listOf(
                Ray(p.x, p.y, s, r, max(s * 0.14f, 2f)),
                Ray(p.x, p.y, s, r + PIF / 2f, max(s * 0.14f, 2f)),
            )
            else -> emptyList()
        }
    }

    /** Slender diamond (pointed at both tips) approximating a tapered ray. */
    private fun spike(cx: Float, cy: Float, length: Float, angle: Float, width: Float): FloatArray {
        val dx = cos(angle); val dy = sin(angle)
        val nx = -dy; val ny = dx
        val half = length / 2f; val hw = max(width, MIN_LINE_WIDTH) / 2f
        return floatArrayOf(
            cx + dx * half, cy + dy * half,
            cx + nx * hw, cy + ny * hw,
            cx - dx * half, cy - dy * half,
            cx - nx * hw, cy - ny * hw,
        )
    }

    /** Grass blade: wide at the base (particle centre), curving to a fine tip. */
    private fun blade(p: Particle): FloatArray {
        val a = p.rotation - PIF / 2f      // rotation 0 = pointing up
        val n = 10
        val left = ArrayList<Float>(); val right = ArrayList<Float>()
        for (i in 0 until n) {
            val t = i / (n - 1f)
            val ang = a + p.bend * t
            val cx = p.x + cos(ang) * p.size * t
            val cy = p.y + sin(ang) * p.size * t
            val hw = max(p.size * 0.1f * (1 - t), if (i == n - 1) 0.3f else MIN_LINE_WIDTH / 2f)
            val nx = -sin(ang); val ny = cos(ang)
            left += cx + nx * hw; left += cy + ny * hw
            right += cx - nx * hw; right += cy - ny * hw
        }
        val out = FloatArray(left.size + right.size)
        for (i in 0 until n) { out[i * 2] = left[i * 2]; out[i * 2 + 1] = left[i * 2 + 1] }
        for (i in 0 until n) {
            val j = n - 1 - i
            out[(n + i) * 2] = right[j * 2]; out[(n + i) * 2 + 1] = right[j * 2 + 1]
        }
        return out
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    const val WHITE = 0xFFFFFFFF.toInt()
}
