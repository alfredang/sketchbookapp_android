package com.sketchbook.app

import com.sketchbook.app.data.DocumentStore
import com.sketchbook.app.model.BrushType
import com.sketchbook.app.model.Layer
import com.sketchbook.app.model.LayerBlendMode
import com.sketchbook.app.model.SketchDocument
import com.sketchbook.app.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SerializationTest {
    private val json = DocumentStore.JSON

    /** A document as written by Android 1.0: enum brush names, no blend / clip fields. */
    private val legacy = """
        {"id":"doc1","title":"Old","createdAt":1,"modifiedAt":2,"template":"GRID",
         "canvasWidth":800.0,"canvasHeight":600.0,"backgroundHex":"#FFFFFF",
         "pages":[{"id":"p1","activeLayerIndex":0,"layers":[
           {"id":"l1","name":"Layer 1","isVisible":true,"isLocked":false,"opacity":0.5,
            "strokes":[
              {"brush":"PEN","colorHex":"#FF111418","width":5.0,"points":[{"x":1.0,"y":2.0,"p":1.0}]},
              {"brush":"STARDUST","colorHex":"#FF111418","width":20.0,"points":[{"x":3.0,"y":4.0,"p":1.0}],"seed":42},
              {"brush":"BRUSH_PEN","colorHex":"#FF111418","width":8.0,"points":[]}
            ]}
         ]}],
         "currentPageIndex":0,"isFavorite":false}
    """.trimIndent()

    @Test fun legacyDocumentLoads() {
        val doc = json.decodeFromString(SketchDocument.serializer(), legacy)
        val layer = doc.pages[0].layers[0]
        assertEquals(LayerBlendMode.NORMAL, layer.blendMode)
        assertFalse(layer.isClipped)
        assertEquals(0.5f, layer.opacity)
        assertEquals("pen", layer.strokes[0].brush.id)
        assertEquals("stardust", layer.strokes[1].brush.id)
        assertEquals(42L, layer.strokes[1].seed)
        assertEquals("brushPen", layer.strokes[2].brush.id)
    }

    @Test fun unknownValuesFallBack() {
        val src = """{"id":"l","name":"x","blendMode":"vividLight","isClipped":true,
            "strokes":[{"brush":"notABrush","points":[]}]}"""
        val layer = json.decodeFromString(Layer.serializer(), src)
        assertEquals(LayerBlendMode.NORMAL, layer.blendMode)
        assertTrue(layer.isClipped)
        assertEquals(BrushType.PEN, layer.strokes[0].brush)
    }

    @Test fun newFieldsRoundTrip() {
        val layer = Layer(
            name = "Stars", blendMode = LayerBlendMode.SCREEN, isClipped = true,
            strokes = listOf(Stroke(brush = BrushType.fromId("magicWand")!!, seed = 7L)),
        )
        val text = json.encodeToString(Layer.serializer(), layer)
        assertTrue(text.contains("\"screen\""))
        assertTrue(text.contains("\"magicWand\""))
        val back = json.decodeFromString(Layer.serializer(), text)
        assertEquals(layer, back)
    }

    @Test fun everyBlendModeRoundTrips() {
        LayerBlendMode.entries.forEach { m ->
            val back = json.decodeFromString(Layer.serializer(),
                json.encodeToString(Layer.serializer(), Layer(blendMode = m)))
            assertEquals(m, back.blendMode)
        }
        assertEquals(17, LayerBlendMode.entries.size)
    }
}
