package com.sketchbook.app.drawing

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.sketchbook.app.model.BrushType
import com.sketchbook.app.model.InkKind
import com.sketchbook.app.model.Stroke
import com.sketchbook.app.model.StrokePoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders vector strokes onto an android.graphics.Canvas: the ink model of the
 * stroke's brush, its stroke effects (glow, strands, dashes ...) and particle
 * (stamp) brushes. Rendering is a pure function of the stored stroke (points,
 * colour, width, seed), so live previews and re-renders always match.
 */
object BrushRenderer {

    fun parseColor(hex: String): Int = runCatching {
        Color.parseColor(hex)
    }.getOrDefault(Color.BLACK)

    /** Draw a full stroke (committed or live preview) onto the canvas. */
    fun drawStroke(canvas: Canvas, stroke: Stroke) {
        if (stroke.points.isEmpty()) return
        if (stroke.isEraser) {
            drawPath(canvas, stroke.points, eraserPaint(stroke.eraserWidth))
            return
        }
        val brush = stroke.brush
        val color = parseColor(stroke.colorHex)
        val argb = ColorMath.scaleAlpha(color, brush.opacity)
        val stamp = brush.stamp
        if (stamp != null) {
            drawParticles(canvas, StampEngine.scatterAlong(stroke.points, stamp, stroke.width, argb, stroke.seed))
            return
        }
        if (brush.effects.isEmpty()) {
            // Per-brush pressure / speed / jitter / taper (1.8). Soft (blurred)
            // brushes stay one path: a blur per segment is too slow to draw live.
            val profile = if (brush.softness > 0f) null
                else DynamicsEngine.profile(stroke.points, brush.dynamics, stroke.seed)
            val inkArgb = if (profile != null) ColorMath.scaleAlpha(argb, profile.alpha) else argb
            drawPass(canvas, InkPass(stroke.points, inkArgb, brush.ink), stroke.width, brush, smooth = true, profile = profile)
            return
        }
        val result = StrokeEffects.apply(brush.effects, stroke.points, argb, brush.ink, stroke.width, stroke.seed)
        result.passes.forEach { drawPass(canvas, it, stroke.width, brush, smooth = false) }
        drawParticles(canvas, result.particles)
    }

    private fun eraserPaint(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = width
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    // ---------------------------------------------------------------- Ink

    private fun inkPressure(ink: InkKind, brush: BrushType): Boolean =
        if (ink == brush.ink) brush.pressureSensitive
        else ink == InkKind.PEN || ink == InkKind.FOUNTAIN_PEN || ink == InkKind.PENCIL

    private fun inkSoftness(pass: InkPass, brush: BrushType): Float = when {
        pass.glow -> 0.6f
        pass.ink == brush.ink -> brush.softness
        pass.ink == InkKind.WATERCOLOR -> 0.5f
        pass.ink == InkKind.CRAYON -> 0.25f
        else -> 0f
    }

    /** Draw one ink pass. [smooth] uses a quadratic-smoothed path (raw input points). */
    private fun drawPass(
        canvas: Canvas, pass: InkPass, strokeWidth: Float, brush: BrushType, smooth: Boolean,
        profile: DynamicsEngine.Profile? = null,
    ) {
        val pts = pass.pts
        if (pts.isEmpty()) return
        val width = max(strokeWidth * pass.widthScale, 0.6f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = if (brush.squareCap && pass.ink == brush.ink) Paint.Cap.SQUARE else Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.strokeWidth = width
            color = pass.argb
            val soft = inkSoftness(pass, brush)
            if (soft > 0f) maskFilter = BlurMaskFilter(max(width * soft, 1f), BlurMaskFilter.Blur.NORMAL)
        }
        val fountain = pass.ink == InkKind.FOUNTAIN_PEN
        val variable = pts.size > 1 && when {
            profile != null -> !profile.isUniform || fountain
            else -> inkPressure(pass.ink, brush) || fountain
        }
        if (!variable) {
            drawPath(canvas, pts, paint, smooth)
            return
        }
        // Variable width is drawn as overlapping round segments; draw them opaque
        // into an offscreen layer and apply the alpha once, so joints don't darken.
        val alpha = Color.alpha(pass.argb)
        val bounds = if (alpha < 255) boundsOf(pts, width * 2f) else null
        if (bounds != null) {
            canvas.saveLayerAlpha(bounds, alpha)
            paint.alpha = 255
        }
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            var w = if (profile != null) {
                width * (profile.width[i - 1] + profile.width[i]) / 2f
            } else {
                width * (0.45f + 0.75f * ((a.p + b.p) / 2f).coerceIn(0.05f, 1f))
            }
            if (fountain) {
                // Chisel nib held at 45 degrees: thin along the nib, broad across it.
                val ang = atan2(b.y - a.y, b.x - a.x)
                w *= 0.3f + 0.75f * abs(sin(ang - 0.785f))
            }
            paint.strokeWidth = max(w, 0.6f)
            canvas.drawLine(a.x, a.y, b.x, b.y, paint)
        }
        if (bounds != null) canvas.restore()
    }

    private fun boundsOf(pts: List<StrokePoint>, pad: Float): RectF {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var bt = -Float.MAX_VALUE
        for (p in pts) { l = min(l, p.x); t = min(t, p.y); r = max(r, p.x); bt = max(bt, p.y) }
        return RectF(l - pad, t - pad, r + pad, bt + pad)
    }

    private fun drawPath(canvas: Canvas, points: List<StrokePoint>, paint: Paint, smooth: Boolean = true) {
        if (points.size == 1) {
            val fill = Paint(paint).apply { style = Paint.Style.FILL }
            canvas.drawCircle(points[0].x, points[0].y, paint.strokeWidth / 2f, fill)
            return
        }
        canvas.drawPath(if (smooth) smoothPath(points) else polyPath(points), paint)
    }

    private fun polyPath(points: List<StrokePoint>): Path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }

    /** Quadratic-smoothed path through the sampled points. */
    fun smoothPath(points: List<StrokePoint>): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(points[0].x, points[0].y)
        if (points.size == 2) {
            path.lineTo(points[1].x, points[1].y)
            return path
        }
        for (i in 1 until points.size - 1) {
            val midX = (points[i].x + points[i + 1].x) / 2f
            val midY = (points[i].y + points[i + 1].y) / 2f
            path.quadTo(points[i].x, points[i].y, midX, midY)
        }
        val last = points.last()
        path.lineTo(last.x, last.y)
        return path
    }

    // ---------------------------------------------------------------- Particles

    fun drawParticles(canvas: Canvas, particles: List<Particle>) {
        if (particles.isEmpty()) return
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }
        val path = Path()
        for (p in particles) {
            for (prim in StampEngine.primitives(p)) {
                when (prim) {
                    is Prim.Circle -> {
                        fill.color = prim.argb
                        canvas.drawCircle(prim.x, prim.y, prim.r, fill)
                    }
                    is Prim.Ring -> {
                        line.color = prim.argb
                        line.strokeWidth = prim.width
                        canvas.drawCircle(prim.x, prim.y, prim.r, line)
                    }
                    is Prim.Bar -> {
                        line.color = prim.argb
                        line.strokeWidth = prim.width
                        canvas.drawLine(prim.x1, prim.y1, prim.x2, prim.y2, line)
                    }
                    is Prim.Poly -> {
                        fill.color = prim.argb
                        path.rewind()
                        val a = prim.pts
                        path.moveTo(a[0], a[1])
                        var i = 2
                        while (i < a.size) { path.lineTo(a[i], a[i + 1]); i += 2 }
                        path.close()
                        canvas.drawPath(path, fill)
                    }
                }
            }
        }
    }

    /** Angle helper used by callers that orient arrow heads etc. */
    fun segmentAngle(a: StrokePoint, b: StrokePoint): Float =
        atan2(b.y - a.y, b.x - a.x)
}
