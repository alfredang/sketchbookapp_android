package com.sketchbook.app.drawing

import android.graphics.BlendMode
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import com.sketchbook.app.model.Layer
import com.sketchbook.app.model.LayerBlendMode

/**
 * Maps layer blend modes onto the Android renderer. Android 10+ (API 29) has
 * every mode natively via [BlendMode]; on Android 8-9 the modes PorterDuff
 * offers are used and the rest draw as Normal.
 */
object BlendModes {

    /** True when [mode] renders exactly on this device. */
    fun isSupported(mode: LayerBlendMode): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || legacy(mode) != null || mode == LayerBlendMode.NORMAL

    /** A paint that composites a layer with its opacity and blend mode. */
    fun layerPaint(layer: Layer): Paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
        apply(this, layer.blendMode)
    }

    fun apply(paint: Paint, mode: LayerBlendMode) {
        if (mode == LayerBlendMode.NORMAL) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.blendMode = native(mode)
        } else {
            legacy(mode)?.let { paint.xfermode = PorterDuffXfermode(it) }
        }
    }

    private fun native(mode: LayerBlendMode): BlendMode = when (mode) {
        LayerBlendMode.NORMAL -> BlendMode.SRC_OVER
        LayerBlendMode.MULTIPLY -> BlendMode.MULTIPLY
        LayerBlendMode.DARKEN -> BlendMode.DARKEN
        LayerBlendMode.COLOR_BURN -> BlendMode.COLOR_BURN
        LayerBlendMode.SCREEN -> BlendMode.SCREEN
        LayerBlendMode.LIGHTEN -> BlendMode.LIGHTEN
        LayerBlendMode.COLOR_DODGE -> BlendMode.COLOR_DODGE
        LayerBlendMode.ADD -> BlendMode.PLUS
        LayerBlendMode.OVERLAY -> BlendMode.OVERLAY
        LayerBlendMode.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
        LayerBlendMode.HARD_LIGHT -> BlendMode.HARD_LIGHT
        LayerBlendMode.DIFFERENCE -> BlendMode.DIFFERENCE
        LayerBlendMode.EXCLUSION -> BlendMode.EXCLUSION
        LayerBlendMode.HUE -> BlendMode.HUE
        LayerBlendMode.SATURATION -> BlendMode.SATURATION
        LayerBlendMode.COLOR -> BlendMode.COLOR
        LayerBlendMode.LUMINOSITY -> BlendMode.LUMINOSITY
    }

    private fun legacy(mode: LayerBlendMode): PorterDuff.Mode? = when (mode) {
        LayerBlendMode.DARKEN -> PorterDuff.Mode.DARKEN
        LayerBlendMode.LIGHTEN -> PorterDuff.Mode.LIGHTEN
        LayerBlendMode.SCREEN -> PorterDuff.Mode.SCREEN
        LayerBlendMode.ADD -> PorterDuff.Mode.ADD
        LayerBlendMode.OVERLAY -> PorterDuff.Mode.OVERLAY
        LayerBlendMode.MULTIPLY -> PorterDuff.Mode.MULTIPLY
        else -> null
    }

    /** Destination-in paint: keeps what is below only where the drawn bitmap has paint. */
    fun maskPaint(): Paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
}
