package com.sketchbook.app.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Base64
import com.sketchbook.app.model.Layer
import com.sketchbook.app.model.Page
import com.sketchbook.app.model.SketchDocument
import java.io.ByteArrayOutputStream

/**
 * Rasterises layers, pages and whole documents. All bitmap math lives here so
 * rendering is consistent everywhere (canvas, thumbnails, fills, adjustments).
 */
object LayerCompositor {

    // Cache of decoded per-layer base images keyed by layer id (value = base64 identity + bitmap).
    private val imageCache = HashMap<String, Pair<String, Bitmap>>()

    fun decodeLayerImage(layer: Layer): Bitmap? {
        val b64 = layer.imageBase64 ?: return null
        imageCache[layer.id]?.let { (key, bmp) -> if (key === b64 || key == b64) return bmp }
        return runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()?.also { imageCache[layer.id] = b64 to it }
    }

    fun encodePng(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Render one layer (base image + strokes, eraser-aware) into an ARGB bitmap. */
    fun renderLayer(layer: Layer, w: Int, h: Int, scale: Float = 1f): Bitmap {
        val bmp = Bitmap.createBitmap(
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        drawLayerContent(canvas, layer, w, h)
        return bmp
    }

    /** Draw a layer's content (image below, strokes above) at canvas coordinates. */
    fun drawLayerContent(canvas: Canvas, layer: Layer, w: Int, h: Int) {
        decodeLayerImage(layer)?.let { img ->
            canvas.drawBitmap(img, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        for (stroke in layer.strokes) {
            BrushRenderer.drawStroke(canvas, stroke)
        }
    }

    /**
     * Composite a page. When [includeBackground] is false only the artwork is rendered
     * (used by flood-fill boundary detection so template lines never fence fills).
     */
    fun renderPage(
        document: SketchDocument,
        page: Page,
        scale: Float = 1f,
        includeBackground: Boolean = true,
        includeReference: Boolean = false,
    ): Bitmap {
        val w = document.canvasWidth.toInt()
        val h = document.canvasHeight.toInt()
        val bmp = Bitmap.createBitmap(
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        if (includeBackground) {
            canvas.drawColor(BrushRenderer.parseColor(document.backgroundHex))
            TemplateRenderer.draw(canvas, document.template, w.toFloat(), h.toFloat())
        }
        compositeLayers(canvas, page.layers, w, h, includeReference) { renderLayer(it, w, h) }
        return bmp
    }

    /**
     * Composite [layers] bottom-to-top onto [canvas], honouring visibility,
     * opacity, blend mode and clipping masks. [bitmapFor] supplies each layer's
     * full-alpha pixels (opacity is applied exactly once, here).
     */
    fun compositeLayers(
        canvas: Canvas, layers: List<Layer>, w: Int, h: Int, includeReference: Boolean,
        recycleAfter: Boolean = true,
        bitmapFor: (Layer) -> Bitmap,
    ) {
        val rect = Rect(0, 0, w, h)
        val owned = HashMap<String, Bitmap>()
        fun bmp(layer: Layer) = owned.getOrPut(layer.id) { bitmapFor(layer) }
        layers.forEachIndexed { i, layer ->
            if (!layer.isVisible) return@forEachIndexed
            if (layer.isReference && !includeReference) return@forEachIndexed
            val base = clipBase(layers, i)
            if (layer.isClipped && base != null) {
                if (!layers[base].isVisible) return@forEachIndexed
                canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), BlendModes.layerPaint(layer))
                canvas.drawBitmap(bmp(layer), null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
                canvas.drawBitmap(bmp(layers[base]), null, rect, BlendModes.maskPaint())
                canvas.restore()
            } else {
                canvas.drawBitmap(bmp(layer), null, rect, BlendModes.layerPaint(layer))
            }
        }
        if (recycleAfter) owned.values.forEach { it.recycle() }
    }

    /** Nearest non-clipped layer below [index] (the clipping base), or null. */
    fun clipBase(layers: List<Layer>, index: Int): Int? {
        if (layers.getOrNull(index)?.isClipped != true) return null
        var i = index - 1
        while (i >= 0) {
            if (!layers[i].isClipped) return i
            i--
        }
        return null
    }

    /**
     * Flatten [upper] onto [lower] (Merge Down) with the upper layer's opacity,
     * blend mode and clipping. The lower layer keeps its own opacity property,
     * so its pixels are drawn at full alpha here (opacity applied once, later).
     */
    fun merge(upper: Layer, lower: Layer, w: Int, h: Int): Bitmap {
        val base = renderLayer(lower, w, h)
        val top = renderLayer(upper, w, h)
        if (upper.isClipped) Canvas(top).drawBitmap(base, 0f, 0f, BlendModes.maskPaint())
        Canvas(base).drawBitmap(top, 0f, 0f, BlendModes.layerPaint(upper))
        top.recycle()
        return base
    }

    /** Small preview of one layer on the paper colour (layers panel). */
    fun layerThumbnail(full: Bitmap, backgroundHex: String, maxEdge: Int = 96): Bitmap {
        val scale = maxEdge.toFloat() / maxOf(full.width, full.height)
        val tw = (full.width * scale).toInt().coerceAtLeast(1)
        val th = (full.height * scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(BrushRenderer.parseColor(backgroundHex))
        c.drawBitmap(full, null, Rect(0, 0, tw, th), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Small PNG thumbnail (max edge [maxEdge]) of the current page, base64-encoded. */
    fun thumbnailBase64(document: SketchDocument, maxEdge: Int = 512): String {
        val scale = maxEdge.toFloat() / maxOf(document.canvasWidth, document.canvasHeight)
        val bmp = renderPage(document, document.currentPage, scale = scale)
        val b64 = encodePng(bmp)
        bmp.recycle()
        return b64
    }

    /** Flatten a layer (image + strokes) into a raster-only layer. */
    fun flattenLayer(layer: Layer, w: Int, h: Int): Layer {
        val bmp = renderLayer(layer, w, h)
        val flattened = layer.copy(imageBase64 = encodePng(bmp), strokes = emptyList())
        bmp.recycle()
        imageCache.remove(layer.id)
        return flattened
    }

    fun invalidateCache(layerId: String) {
        imageCache.remove(layerId)
    }

    fun clearCache() = imageCache.clear()
}
