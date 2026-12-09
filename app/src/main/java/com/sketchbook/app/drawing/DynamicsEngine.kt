package com.sketchbook.app.drawing

import com.sketchbook.app.model.BrushDynamics
import com.sketchbook.app.model.StrokePoint
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Per-point width factors (and a stroke opacity) from a brush's [BrushDynamics]:
 * pressure normalised to the stroke's firmest point (finger input = full
 * pressure), speed from the spacing of the input samples, smooth seeded jitter
 * and a smoothstep taper at both ends. Pure: the same stroke always renders the
 * same way, live and after commit.
 */
object DynamicsEngine {

    class Profile(val width: FloatArray, val alpha: Float) {
        val isUniform: Boolean get() = alpha > 0.995f && width.all { it in 0.98f..1.02f }
    }

    fun profile(pts: List<StrokePoint>, d: BrushDynamics, seed: Long): Profile? {
        val n = pts.size
        if (n < 2) return null

        val forces = FloatArray(n) { pts[it].p.coerceAtLeast(0f) }
        val fMax = forces.max()
        val fMin = forces.min()
        val hasPressure = fMax > 0.01f && (fMax - fMin) > fMax * 0.05f
        val pressure = smoothed(FloatArray(n) { if (hasPressure) min(forces[it] / fMax, 1f) else 1f }, 2)

        // Distance per input sample is the speed proxy (~120 Hz pointer events).
        val speed = smoothed(FloatArray(n) { i ->
            val a = (i - 1).coerceAtLeast(0); val b = (i + 1).coerceAtMost(n - 1)
            hypot(pts[b].x - pts[a].x, pts[b].y - pts[a].y) / (b - a).coerceAtLeast(1)
        }, 3).let { s -> FloatArray(n) { ((s[it] - 1.25f) / 11.25f).coerceIn(0f, 1f) } }

        val cum = FloatArray(n)
        for (i in 1 until n) cum[i] = cum[i - 1] + hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        val total = cum[n - 1]
        val noise = if (d.sizeJitter > 0f) noise(cum, 18f, seed) else null
        val span = (d.taper * min(total * 0.35f, 220f)).coerceAtLeast(1f)

        val width = FloatArray(n) { i ->
            val pr = pressure[i]; val sp = speed[i]
            var size = 1f - d.pressureSize * (1f - pr.pow(0.9f)) * 0.92f
            size *= if (d.speedSize >= 0f) 1f - d.speedSize * 0.65f * sp else 1f + d.speedSize * 0.65f * (1f - sp)
            if (noise != null) size *= 1f + d.sizeJitter * 0.6f * noise[i]
            if (d.taper > 0.001f) {
                val f = min(1f, min(cum[i], total - cum[i]) / span)
                size *= 0.12f + 0.88f * (f * f * (3f - 2f * f))
            }
            size.coerceAtLeast(0.05f)
        }
        // One opacity for the stroke from its average pressure: per-segment alpha
        // would bead where the round segments overlap.
        val mean = pressure.average().toFloat()
        val alpha = (1f - d.pressureOpacity * (1f - mean) * 0.85f).coerceIn(0.05f, 1f)
        return Profile(width, alpha)
    }

    private fun smoothed(v: FloatArray, passes: Int): FloatArray {
        if (v.size < 3) return v
        var a = v.copyOf(); var b = v.copyOf()
        repeat(passes) {
            for (i in 1 until a.size - 1) b[i] = (a[i - 1] + 2 * a[i] + a[i + 1]) / 4f
            val t = a; a = b; b = t
        }
        return a
    }

    /** Smooth value noise in -1..1 along the stroke, seeded by the stroke. */
    private fun noise(cum: FloatArray, wavelength: Float, seed: Long): FloatArray {
        val knots = (cum.last() / wavelength).toInt() + 2
        val rng = Random(seed)
        val values = FloatArray(knots) { rng.nextFloat() * 2f - 1f }
        return FloatArray(cum.size) { k ->
            val x = cum[k] / wavelength
            val i = x.toInt(); val f = x - i
            val e = f * f * (3f - 2f * f)
            values[min(i, knots - 1)] * (1f - e) + values[min(i + 1, knots - 1)] * e
        }
    }
}
