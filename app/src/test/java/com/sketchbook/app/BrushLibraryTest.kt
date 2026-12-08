package com.sketchbook.app

import com.sketchbook.app.model.BrushType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushLibraryTest {

    private fun iosIds(): List<Triple<String, String, String>> =
        javaClass.classLoader!!.getResource("ios_brush_ids.txt")!!.readText()
            .lines().filter { it.isNotBlank() }
            .map { line -> line.split("|").let { Triple(it[0], it[1], it[2]) } }

    @Test fun libraryHas155UniqueIds() {
        val ids = BrushType.library.map { it.id }
        assertEquals(155, ids.size)
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun everyCategoryHasBrushes() {
        assertEquals(20, BrushType.Category.entries.size)
        BrushType.Category.entries.forEach { c ->
            assertTrue("empty category $c", BrushType.brushes(c).isNotEmpty())
        }
    }

    @Test fun idsTitlesAndCategoriesMatchIos() {
        val ios = iosIds()
        assertEquals(155, ios.size)
        val android = BrushType.library.associateBy { it.id }
        ios.forEach { (id, title, _) ->
            val b = android[id]
            assertNotNull("missing iOS brush $id", b)
            assertEquals("title for $id", title, b!!.title)
        }
        // Same order as the iOS library.
        assertEquals(ios.map { it.first }, BrushType.library.map { it.id })
    }

    @Test fun legacyIdsResolve() {
        BrushType.LEGACY_IDS.forEach { (legacy, id) ->
            assertEquals(id, BrushType.fromId(legacy)?.id)
        }
        assertEquals("pen", BrushType.fromId("PEN")!!.id)
        assertTrue(BrushType.fromId("STARDUST")!!.isStamp)
    }
}
