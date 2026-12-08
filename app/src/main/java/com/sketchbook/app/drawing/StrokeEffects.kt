package com.sketchbook.app.drawing

import com.sketchbook.app.model.InkKind
import com.sketchbook.app.model.StrokeEffect
import com.sketchbook.app.model.StrokePoint
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * One ink pass of a processed stroke: a line over [pts] drawn with [ink] at
 * `stroke width x widthScale`. [glow] passes get a soft blurred edge.
 */
data class InkPass(
    val pts: List<StrokePoint>,
    val argb: Int,
    val ink: InkKind,
    val widthScale: Float = 1f,
    val glow: Boolean = false,
)

/**
 * Per-stroke brush effects (glow, bristle strands, sketchy copies, outline,
 * shadow, dashes, rainbow, jagged, sprinkle trails), a native port of the iOS
 * StrokeEffects. Pure geometry: it turns one stroke into ink passes plus
 * particles; [BrushRenderer] draws them. Randomness comes from the stroke seed,
 * so the live preview matches the committed stroke.
 */
object StrokeEffects {

    /** Resample spacing (canvas px) for effect geometry. */
    const val SAMPLE_SPACING = 3f

    class Result(val passes: List<InkPass>, val particles: List<Particle>)

    fun apply(
        effects: List<StrokeEffect>, points: List<StrokePoint>, argb: Int,
        ink: InkKind, width: Float, seed: Long,
    ): Result {
        val rnd = Random(seed xor 0x5EEDL)
        val pts = resample(points, SAMPLE_SPACING)
        val base = InkPass(pts, argb, ink)
        if (pts.size < 2) return Result(listOf(InkPass(points, argb, ink)), emptyList())

        // Particle trails are computed ONCE from the original line and laid on top.
        val particles = ArrayList<Particle>()
        for (e in effects) {
            if (e is StrokeEffect.Sprinkle) {
                particles += StampEngine.along(
                    pts, e.style, max(width * e.size, 24f), argb, e.every, rnd,
                )
            }
        }
        var passes = listOf(base)
        for (e in effects) {
            if (e is StrokeEffect.Sprinkle) continue
            passes = passes.flatMap { apply(e, it, width, rnd) }
        }
        return Result(passes, particles)
    }

    private fun apply(effect: StrokeEffect, pass: InkPass, width: Float, rnd: Random): List<InkPass> {
        val pts = pass.pts
        if (pts.size < 2) return listOf(pass)
        val color = pass.argb
        val w = width * pass.widthScale
        return when (effect) {
            is StrokeEffect.Glow -> buildList {
                add(pass.copy(argb = ColorMath.scaleAlpha(color, 0.16f), ink = InkKind.MARKER,
                    widthScale = pass.widthScale * (1 + effect.spread * 2.2f), glow = true))
                add(pass.copy(argb = ColorMath.scaleAlpha(color, 0.3f), ink = InkKind.MARKER,
                    widthScale = pass.widthScale * (1 + effect.spread), glow = true))
                add(pass)
                if (effect.core) add(pass.copy(argb = ColorMath.mix(color, StampEngine.WHITE, 0.85f),
                    ink = InkKind.PEN, widthScale = pass.widthScale * 0.38f))
            }
            is StrokeEffect.Strands -> {
                val normals = normals(pts)
                val count = max(effect.count, 1)
                val j = effect.jitter
                List(count) { k ->
                    val f = if (count > 1) k.toFloat() / (count - 1) - 0.5f else 0f
                    val off = f * effect.spread * w + sym(rnd, j) * w * 0.3f
                    val wScale = (2.2f / count) * (1 + sym(rnd, j) * 0.5f)
                    val a = if (j > 0) 0.55f + rnd.nextFloat() * 0.45f else 1f
                    // Bristles drop out at slightly different points.
                    val trimStart = if (j > 0) (pts.size * rnd.nextFloat() * 0.08f).toInt() else 0
                    val trimEnd = if (j > 0) (pts.size * rnd.nextFloat() * 0.12f).toInt() else 0
                    val end = max(trimStart + 2, pts.size - trimEnd).coerceAtMost(pts.size)
                    val moved = (trimStart until end).map { i -> offset(pts[i], normals[i], off) }
                    pass.copy(pts = moved, argb = ColorMath.scaleAlpha(color, a),
                        widthScale = pass.widthScale * max(wScale, 0.08f))
                }
            }
            is StrokeEffect.Sketchy -> {
                val normals = normals(pts)
                val out = mutableListOf(pass)
                repeat(effect.copies) {
                    val phase = rnd.nextFloat() * 2f * Math.PI.toFloat()
                    val freq = 0.01f + rnd.nextFloat() * 0.02f
                    val amp = effect.wobble * w
                    val moved = pts.mapIndexed { i, p -> offset(p, normals[i], amp * sin(i * freq * 6 + phase)) }
                    out += pass.copy(pts = moved, argb = ColorMath.scaleAlpha(color, 0.45f),
                        widthScale = pass.widthScale * 0.6f)
                }
                out
            }
            is StrokeEffect.Outline -> listOf(
                pass, pass.copy(argb = effect.inner, widthScale = pass.widthScale * 0.5f),
            )
            is StrokeEffect.Shadow -> {
                val moved = pts.map { it.copy(x = it.x + effect.dx * w, y = it.y + effect.dy * w) }
                listOf(pass.copy(pts = moved, argb = ColorMath.withAlpha(0xFF000000.toInt(), effect.alpha)), pass)
            }
            is StrokeEffect.Dashed -> segments(pts, effect.dash * max(w, 2f), effect.gap * max(w, 2f))
                .map { pass.copy(pts = it) }
            is StrokeEffect.Rainbow -> {
                val hsb = ColorMath.toHsb(color)
                var s = hsb[1]; var v = hsb[2]
                if (effect.range >= 0.5f) { s = max(s, 0.8f); v = max(v, 0.95f) }
                val pieces = segments(pts, effect.segment * max(w, 3f), 0f, overlap = true)
                pieces.mapIndexed { i, piece ->
                    val t = i.toFloat() / max(pieces.size, 8)
                    pass.copy(pts = piece, argb = ColorMath.fromHsb((hsb[0] + t * effect.range) % 1f, s, v, hsb[3]))
                }
            }
            is StrokeEffect.Jagged -> {
                val normals = normals(pts)
                val every = max(effect.step.toInt(), 2)
                val moved = ArrayList<StrokePoint>()
                var i = 0
                while (i < pts.size) {
                    val o = if ((i / every) % 2 == 0) effect.amplitude * w else -effect.amplitude * w
                    moved += offset(pts[i], normals[i], o * (0.4f + rnd.nextFloat() * 0.8f))
                    i += every
                }
                moved += pts.last()
                listOf(pass.copy(pts = moved))
            }
            is StrokeEffect.Sprinkle -> listOf(pass)
        }
    }

    // ---------------------------------------------------------------- Path helpers

    /** Evenly spaced points along the polyline (pressure interpolated). */
    fun resample(points: List<StrokePoint>, spacing: Float): List<StrokePoint> {
        if (points.size < 2) return points
        val out = ArrayList<StrokePoint>()
        out += points[0]
        var carry = 0f
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val seg = hypot(b.x - a.x, b.y - a.y)
            if (seg <= 0f) continue
            var d = spacing - carry
            while (d <= seg) {
                val t = d / seg
                out += StrokePoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.p + (b.p - a.p) * t)
                d += spacing
            }
            carry = seg - (d - spacing)
        }
        val last = points.last()
        if (out.last().x != last.x || out.last().y != last.y) out += last
        return out
    }

    private fun sym(rnd: Random, j: Float): Float = if (j > 0f) (rnd.nextFloat() * 2f - 1f) * j else 0f

    /** Unit normals (smoothed over +/-2 samples). */
    private fun normals(pts: List<StrokePoint>): List<Pair<Float, Float>> = pts.indices.map { i ->
        val a = pts[max(i - 2, 0)]; val b = pts[minOf(i + 2, pts.size - 1)]
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = max(hypot(dx, dy), 0.0001f)
        -dy / len to dx / len
    }

    private fun offset(p: StrokePoint, n: Pair<Float, Float>, d: Float) =
        p.copy(x = p.x + n.first * d, y = p.y + n.second * d)

    /** Split into pieces of length [on] separated by [off] (canvas px). */
    fun segments(pts: List<StrokePoint>, on: Float, off: Float, overlap: Boolean = false): List<List<StrokePoint>> {
        val out = ArrayList<List<StrokePoint>>()
        var current = arrayListOf(pts[0])
        var drawing = true
        var run = 0f
        for (i in 1 until pts.size) {
            run += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
            if (drawing) current += pts[i]
            if (drawing && run >= on) {
                if (current.size >= 2) out += current
                current = if (overlap) arrayListOf(pts[i]) else arrayListOf()
                run = 0f
                drawing = off <= 0f
            } else if (!drawing && run >= off) {
                current = arrayListOf(pts[i])
                run = 0f
                drawing = true
            }
        }
        if (drawing && current.size >= 2) out += current
        return out
    }
}
