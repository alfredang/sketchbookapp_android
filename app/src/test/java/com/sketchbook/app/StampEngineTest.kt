package com.sketchbook.app

import com.sketchbook.app.drawing.Prim
import com.sketchbook.app.drawing.SeededRandom
import com.sketchbook.app.drawing.StampEngine
import com.sketchbook.app.model.BrushType
import com.sketchbook.app.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StampEngineTest {
    private val line = (0..200).map { StrokePoint(20f + it * 6f, 300f + (it % 7) * 3f, 1f) }
    private val ink = 0xFF223344.toInt()

    @Test fun sameSeedSameParticles() {
        val style = BrushType.STARDUST.stamp!!
        val a = StampEngine.scatterAlong(line, style, 40f, ink, 1234L)
        val b = StampEngine.scatterAlong(line, style, 40f, ink, 1234L)
        val c = StampEngine.scatterAlong(line, style, 40f, ink, 99L)
        assertTrue(a.isNotEmpty())
        assertEquals(a, b)
        assertTrue(a != c)
    }

    @Test fun particleCountIsCapped() {
        val long = (0..5000).map { StrokePoint(it.toFloat(), (it % 50).toFloat(), 1f) }
        BrushType.library.filter { it.isStamp }.forEach { b ->
            val ps = StampEngine.scatterAlong(long, b.stamp!!, 30f, ink, 5L)
            assertTrue("${b.id}: ${ps.size}", ps.size <= StampEngine.MAX_PARTICLES)
        }
    }

    @Test fun particlesStayVisible() {
        BrushType.library.filter { it.isStamp }.forEach { b ->
            for (size in listOf(8f, 24f, 60f)) {
                val ps = StampEngine.scatterAlong(line, b.stamp!!, size, ink, 77L)
                assertTrue("${b.id} produced no particles", ps.isNotEmpty())
                ps.forEach { p ->
                    assertTrue("${b.id} particle size ${p.size}",
                        p.size >= StampEngine.minParticleSize(size) - 1e-3f)
                    StampEngine.primitives(p).forEach { prim ->
                        when (prim) {
                            is Prim.Circle -> assertTrue("${b.id} dot ${prim.r * 2}",
                                prim.r * 2 >= StampEngine.MIN_DOT_DIAMETER - 1e-3f)
                            is Prim.Bar -> assertTrue("${b.id} bar ${prim.width}",
                                prim.width >= StampEngine.MIN_LINE_WIDTH - 1e-3f)
                            is Prim.Ring -> assertTrue("${b.id} ring ${prim.width}",
                                prim.width >= StampEngine.MIN_LINE_WIDTH - 1e-3f)
                            is Prim.Poly -> assertTrue(prim.pts.size >= 6)
                        }
                    }
                }
            }
        }
    }

    @Test fun seededRandomIsDeterministic() {
        val a = SeededRandom(42L)
        val b = SeededRandom(42L)
        repeat(100) { assertEquals(a.nextLong(), b.nextLong()) }
        val r = SeededRandom(7L)
        repeat(1000) { val f = r.nextFloat(); assertTrue(f >= 0f && f < 1f) }
    }
}
