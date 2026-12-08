package com.sketchbook.app.drawing

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin ARGB colour helpers (no android.graphics), so the brush engine and
 * pixel operations run identically on device and in JVM unit tests.
 */
object ColorMath {
    fun a(c: Int): Int = (c ushr 24) and 0xFF
    fun r(c: Int): Int = (c shr 16) and 0xFF
    fun g(c: Int): Int = (c shr 8) and 0xFF
    fun b(c: Int): Int = c and 0xFF

    fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** Alpha as 0..1. */
    fun alphaF(c: Int): Float = a(c) / 255f

    fun withAlpha(c: Int, alpha: Float): Int =
        (c and 0x00FFFFFF) or ((alpha * 255f).roundToInt().coerceIn(0, 255) shl 24)

    fun scaleAlpha(c: Int, factor: Float): Int = withAlpha(c, alphaF(c) * factor)

    /** Linear RGB mix toward [other] by [t] (0..1), keeping this colour's alpha. */
    fun mix(c: Int, other: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return argb(
            a(c),
            (r(c) + (r(other) - r(c)) * k).roundToInt(),
            (g(c) + (g(other) - g(c)) * k).roundToInt(),
            (b(c) + (b(other) - b(c)) * k).roundToInt(),
        )
    }

    /** Hue (0..1), saturation, brightness and alpha (all 0..1). */
    fun toHsb(c: Int): FloatArray {
        val rf = r(c) / 255f; val gf = g(c) / 255f; val bf = b(c) / 255f
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf))
        val d = mx - mn
        var h = when {
            d == 0f -> 0f
            mx == rf -> ((gf - bf) / d) % 6f
            mx == gf -> (bf - rf) / d + 2f
            else -> (rf - gf) / d + 4f
        } / 6f
        if (h < 0f) h += 1f
        val s = if (mx == 0f) 0f else d / mx
        return floatArrayOf(h, s, mx, alphaF(c))
    }

    fun fromHsb(h: Float, s: Float, v: Float, alpha: Float = 1f): Int {
        val hh = ((h % 1f) + 1f) % 1f * 6f
        val c = v * s
        val x = c * (1 - abs(hh % 2f - 1))
        val m = v - c
        val (r1, g1, b1) = when (hh.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return argb(
            (alpha * 255f).roundToInt(),
            ((r1 + m) * 255f).roundToInt(),
            ((g1 + m) * 255f).roundToInt(),
            ((b1 + m) * 255f).roundToInt(),
        )
    }

    /** Relative luminance 0..1 (Rec. 601 weights). */
    fun luma(c: Int): Float = (0.299f * r(c) + 0.587f * g(c) + 0.114f * b(c)) / 255f

    fun parseHex(hex: String, fallback: Int = 0xFF000000.toInt()): Int = runCatching {
        val h = hex.removePrefix("#")
        when (h.length) {
            6 -> (0xFF000000 or h.toLong(16)).toInt()
            8 -> h.toLong(16).toInt()
            else -> fallback
        }
    }.getOrDefault(fallback)

    fun toHex(c: Int): String = String.format("#%08X", c)
}
