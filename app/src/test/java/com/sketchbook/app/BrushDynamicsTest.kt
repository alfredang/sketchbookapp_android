package com.sketchbook.app

import com.sketchbook.app.drawing.DynamicsEngine
import com.sketchbook.app.model.BrushType
import com.sketchbook.app.model.PencilGrade
import com.sketchbook.app.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** 1.8: pens sharing an ink model must draw differently (Brush Studio dynamics). */
class BrushDynamicsTest {

    /** A stroke with a pressure swell; [step] = distance per sample (speed). */
    private fun stroke(step: Float = 3f, n: Int = 80) = (0 until n).map { i ->
        val t = i / (n - 1f)
        StrokePoint(i * step, 0f, (0.3f + 0.7f * sin(t * PI).toFloat()))
    }

    private fun widths(id: String, pts: List<StrokePoint> = stroke()) =
        DynamicsEngine.profile(pts, BrushType.fromId(id)!!.dynamics, 7L)!!.width

    private fun spread(w: FloatArray): Float {
        val mid = w.slice(w.size / 4 until 3 * w.size / 4)
        return mid.max() - mid.min()
    }

    @Test fun pensDifferInWidthResponse() {
        val studio = widths("pen"); val gel = widths("gel"); val mono = widths("monoline")
        assertTrue("Studio Pen swells with pressure: ${spread(studio)}", spread(studio) > 0.08f)
        assertTrue("Gel Pen stays far more even: ${spread(gel)}", spread(gel) * 4 < spread(studio))
        assertTrue("Monoline is uniform", mono.all { it in 0.99f..1.01f })
        assertTrue("Studio Pen tapers its ends", studio.first() < 0.2f && studio.last() < 0.2f)
    }

    @Test fun brushPenThinsWhenFast() {
        val slow = widths("brushPen", stroke(step = 1.5f))
        val fast = widths("brushPen", stroke(step = 14f))
        assertTrue(fast[fast.size / 2] < slow[slow.size / 2] * 0.75f)
    }

    @Test fun fingerInputIsFullPressure() {
        val finger = (0 until 40).map { StrokePoint(it * 3f, 0f, 1f) }
        val w = DynamicsEngine.profile(finger, BrushType.fromId("pen")!!.dynamics, 1L)!!
        assertEquals(1f, w.width[w.width.size / 2], 0.02f)
        assertEquals(1f, w.alpha, 0.001f)
    }

    @Test fun pensHaveOwnSizeRanges() {
        val ids = listOf("technical", "pen", "gel", "brushPen")
        val mid = ids.map { BrushType.fromId(it)!!.mapSize(30f) }
        assertTrue("technical < pen < gel < brush pen at the same slider: $mid", mid.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun pencilGradesAreDistinctAndRoundTrip() {
        val grades = PencilGrade.entries
        assertTrue(grades.zipWithNext().all { (a, b) -> b.pointWidth > a.pointWidth && b.whiteLevel < a.whiteLevel })
        for (g in grades) {
            val slider = BrushType.PENCIL.nominalSize(g.pointWidth)
            assertEquals(g.pointWidth, BrushType.PENCIL.mapSize(slider), 0.01f)
        }
    }
}
