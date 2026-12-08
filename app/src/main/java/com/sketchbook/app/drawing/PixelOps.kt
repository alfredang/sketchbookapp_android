package com.sketchbook.app.drawing

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pixel-level adjustments on unpremultiplied ARGB arrays (as returned by
 * Bitmap.getPixels). Pure Kotlin, so they are unit-tested on the JVM; the
 * Bitmap wrappers live in [Adjustments]. All of them keep transparent areas
 * transparent (layers are transparent images).
 */
object PixelOps {

    /** Multiply alpha by [opacity] (0..1). */
    fun opacity(px: IntArray, opacity: Float): IntArray = IntArray(px.size) { i ->
        val c = px[i]
        ColorMath.withAlpha(c, ColorMath.alphaF(c) * opacity.coerceIn(0f, 1f))
    }

    /**
     * Tone curve through (0,0), (.25,.25+shadows), (.5,.5+midtones),
     * (.75,.75+highlights), (1,1), applied to R, G and B.
     */
    fun curves(px: IntArray, shadows: Float, midtones: Float, highlights: Float): IntArray {
        val lut = curveLut(
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
            floatArrayOf(
                0f, (0.25f + shadows).coerceIn(0f, 1f), (0.5f + midtones).coerceIn(0f, 1f),
                (0.75f + highlights).coerceIn(0f, 1f), 1f,
            ),
        )
        return IntArray(px.size) { i ->
            val c = px[i]
            ColorMath.argb(ColorMath.a(c), lut[ColorMath.r(c)], lut[ColorMath.g(c)], lut[ColorMath.b(c)])
        }
    }

    /** 256-entry LUT from a monotone cubic (Fritsch-Carlson) through the points. */
    fun curveLut(xs: FloatArray, ys: FloatArray): IntArray {
        val n = xs.size
        val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / (xs[it + 1] - xs[it]) }
        val m = FloatArray(n)
        m[0] = d[0]; m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) / 2f
        for (i in 0 until n - 1) {
            if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
            val a = m[i] / d[i]; val b = m[i + 1] / d[i]
            val s = a * a + b * b
            if (s > 9f) {
                val t = 3f / kotlin.math.sqrt(s)
                m[i] = t * a * d[i]; m[i + 1] = t * b * d[i]
            }
        }
        return IntArray(256) { v ->
            val x = v / 255f
            var k = 0
            while (k < n - 2 && x > xs[k + 1]) k++
            val h = xs[k + 1] - xs[k]
            val t = (x - xs[k]) / h
            val t2 = t * t; val t3 = t2 * t
            val y = (2 * t3 - 3 * t2 + 1) * ys[k] + (t3 - 2 * t2 + t) * h * m[k] +
                (-2 * t3 + 3 * t2) * ys[k + 1] + (t3 - t2) * h * m[k + 1]
            (y.coerceIn(0f, 1f) * 255f).roundToInt()
        }
    }

    /** Luminance mapped onto a two-colour ramp, blended back by [intensity]. */
    fun gradientMap(px: IntArray, shadow: Int, highlight: Int, intensity: Float): IntArray {
        val k = intensity.coerceIn(0f, 1f)
        return IntArray(px.size) { i ->
            val c = px[i]
            val a = ColorMath.a(c)
            if (a == 0) 0 else {
                val mapped = ColorMath.mix(shadow, highlight, ColorMath.luma(c))
                ColorMath.withAlpha(ColorMath.mix(c or (0xFF shl 24), mapped, k), a / 255f)
            }
        }
    }

    /**
     * Zoom ("perspective") blur: average of [samples] copies scaled about
     * (cx, cy); [amount] is the streak length in px at the far edge.
     */
    fun zoomBlur(px: IntArray, w: Int, h: Int, amount: Float, cx: Float, cy: Float): IntArray {
        if (amount < 0.5f) return px.copyOf()
        val reach = max(hypot(max(cx, w - cx), max(cy, h - cy)), 1f)
        val k = amount / reach
        val samples = (amount / 2f).roundToInt().coerceIn(4, 16)
        val out = IntArray(px.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                for (s in 0 until samples) {
                    val f = 1f - k * s / (samples - 1)
                    val sx = (cx + (x - cx) * f).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + (y - cy) * f).roundToInt().coerceIn(0, h - 1)
                    val c = px[sy * w + sx]
                    val a = ColorMath.a(c)
                    sa += a
                    sr += ColorMath.r(c) * a; sg += ColorMath.g(c) * a; sb += ColorMath.b(c) * a
                }
                out[y * w + x] = if (sa == 0) 0 else ColorMath.argb(
                    sa / samples, sr / sa, sg / sa, sb / sa,
                )
            }
        }
        return out
    }

    /**
     * Digital glitch: horizontal bands shifted sideways (seeded, so the same
     * settings always give the same result), plus an RGB split.
     */
    fun glitch(px: IntArray, w: Int, h: Int, amount: Float, bands: Int, seed: Long): IntArray {
        val rng = SeededRandom(seed)
        val count = max(bands, 2)
        val shifted = IntArray(px.size)
        for (i in 0 until count) {
            val y0 = (i.toFloat() * h / count).toInt()
            val y1 = ((i + 1).toFloat() * h / count).toInt().coerceAtMost(h)
            val roll = rng.nextFloat()
            val shift = if (roll < 0.45f) 0 else
                ((rng.nextFloat() * 2f - 1f) * amount * 0.12f * w).roundToInt()
            for (y in y0 until y1) {
                val row = y * w
                for (x in 0 until w) {
                    val sx = x - shift
                    shifted[row + x] = if (sx in 0 until w) px[row + sx] else 0
                }
            }
        }
        return chromaticAberration(shifted, w, h, amount * 10f)
    }

    /** Shift red one way and blue the other by [offset] px. */
    fun chromaticAberration(px: IntArray, w: Int, h: Int, offset: Float): IntArray {
        val o = offset.roundToInt()
        if (o == 0) return px.copyOf()
        val out = IntArray(px.size)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val cr = if (x - o in 0 until w) px[row + x - o] else 0
                val cg = px[row + x]
                val cb = if (x + o in 0 until w) px[row + x + o] else 0
                val ar = ColorMath.a(cr); val ag = ColorMath.a(cg); val ab = ColorMath.a(cb)
                val a = max(ar, max(ag, ab))
                out[row + x] = if (a == 0) 0 else ColorMath.argb(
                    a,
                    ColorMath.r(cr) * ar / a,
                    ColorMath.g(cg) * ag / a,
                    ColorMath.b(cb) * ab / a,
                )
            }
        }
        return out
    }

    /**
     * Liquify: twirl by [twirlDeg] and pinch (-1) / expand (+1) by [bulge]
     * inside a circle of [radius] px about (cx, cy). Inverse-mapped with
     * bilinear sampling; zero settings return the image unchanged.
     */
    fun liquify(
        px: IntArray, w: Int, h: Int, twirlDeg: Float, bulge: Float,
        radius: Float, cx: Float, cy: Float,
    ): IntArray {
        val out = px.copyOf()
        if (radius < 1f || (twirlDeg == 0f && bulge == 0f)) return out
        val twirl = Math.toRadians(twirlDeg.toDouble()).toFloat()
        val x0 = max(0, floor(cx - radius).toInt()); val x1 = min(w - 1, (cx + radius).toInt() + 1)
        val y0 = max(0, floor(cy - radius).toInt()); val y1 = min(h - 1, (cy + radius).toInt() + 1)
        for (y in y0..y1) {
            for (x in x0..x1) {
                val dx = x - cx; val dy = y - cy
                val r = hypot(dx, dy)
                if (r >= radius) continue
                val t = 1f - r / radius               // 1 at the centre, 0 at the rim
                val ease = t * t * (3f - 2f * t)
                // Expand magnifies the centre: sample closer to it.
                val srcR = r * (1f - bulge * 0.6f * ease).coerceIn(0.05f, 3f)
                val ang = atan2(dy, dx) - twirl * ease
                val sx = cx + cos(ang) * srcR
                val sy = cy + sin(ang) * srcR
                out[y * w + x] = sample(px, w, h, sx, sy)
            }
        }
        return out
    }

    /** Bilinear sample (premultiplied interpolation, unpremultiplied result). */
    fun sample(px: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val fx = x.coerceIn(0f, w - 1f); val fy = y.coerceIn(0f, h - 1f)
        val ix = fx.toInt(); val iy = fy.toInt()
        val jx = min(ix + 1, w - 1); val jy = min(iy + 1, h - 1)
        val tx = fx - ix; val ty = fy - iy
        var a = 0f; var r = 0f; var g = 0f; var b = 0f
        fun acc(c: Int, wgt: Float) {
            val ca = ColorMath.a(c) * wgt
            a += ca; r += ColorMath.r(c) * ca; g += ColorMath.g(c) * ca; b += ColorMath.b(c) * ca
        }
        acc(px[iy * w + ix], (1 - tx) * (1 - ty))
        acc(px[iy * w + jx], tx * (1 - ty))
        acc(px[jy * w + ix], (1 - tx) * ty)
        acc(px[jy * w + jx], tx * ty)
        if (a <= 0.001f) return 0
        return ColorMath.argb(a.roundToInt(), (r / a).roundToInt(), (g / a).roundToInt(), (b / a).roundToInt())
    }
}
