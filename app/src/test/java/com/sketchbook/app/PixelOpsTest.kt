package com.sketchbook.app

import com.sketchbook.app.drawing.ColorMath
import com.sketchbook.app.drawing.PixelOps
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PixelOpsTest {
    private val w = 16
    private val h = 12
    private val px = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        ColorMath.argb(if (x < 2) 0 else 255, x * 15, y * 20, (x * y) % 256)
    }

    private fun close(a: Int, b: Int, tol: Int = 1) =
        abs(ColorMath.a(a) - ColorMath.a(b)) <= tol && abs(ColorMath.r(a) - ColorMath.r(b)) <= tol &&
            abs(ColorMath.g(a) - ColorMath.g(b)) <= tol && abs(ColorMath.b(a) - ColorMath.b(b)) <= tol

    @Test fun identityCurvesKeepPixels() {
        val out = PixelOps.curves(px, 0f, 0f, 0f)
        px.indices.forEach { assertTrue("pixel $it", close(px[it], out[it])) }
    }

    @Test fun opacityScalesAlphaOnly() {
        val out = PixelOps.opacity(px, 0.5f)
        px.indices.forEach { i ->
            assertTrue(abs(ColorMath.a(out[i]) - ColorMath.a(px[i]) / 2) <= 1)
            assertEquals(ColorMath.r(px[i]), ColorMath.r(out[i]))
        }
    }

    @Test fun gradientMapKeepsAlpha() {
        val out = PixelOps.gradientMap(px, 0xFF000033.toInt(), 0xFFFFEE88.toInt(), 1f)
        px.indices.forEach { assertEquals(ColorMath.a(px[it]), ColorMath.a(out[it])) }
    }

    @Test fun zeroLiquifyIsIdentity() {
        val out = PixelOps.liquify(px, w, h, 0f, 0f, 8f, 8f, 6f)
        assertArrayEquals(px, out)
    }

    @Test fun glitchIsDeterministic() {
        val a = PixelOps.glitch(px, w, h, 0.5f, 6, 9L)
        val b = PixelOps.glitch(px, w, h, 0.5f, 6, 9L)
        assertArrayEquals(a, b)
    }

    @Test fun hexRoundTrip() {
        val c = 0x80AABBCC.toInt()
        assertEquals(c, ColorMath.parseHex(ColorMath.toHex(c)))
    }
}
