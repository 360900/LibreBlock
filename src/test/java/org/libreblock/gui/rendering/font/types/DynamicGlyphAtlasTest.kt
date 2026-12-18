/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.font.types

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas.Companion.PAGE_SIZE
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Glyphs rendered on their first draw are packed into 256 pixel pages, one pixel apart, and each changed page is uploaded once per flush */
class DynamicGlyphAtlasTest {

    private fun DynamicGlyphAtlas.add(width: Int, height: Int, coverage: Int = 0xFF) = add(width, height, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f) { _, _ -> coverage }

    /** The pixel position of the top left corner of [glyph] in its page */
    private fun corner(glyph: TextureGlyph) = Math.round(glyph.uvStart.x * PAGE_SIZE - GlyphAtlas.UV_INSET) to Math.round(glyph.uvStart.y * PAGE_SIZE - GlyphAtlas.UV_INSET)

    @Test
    fun `glyphs are packed into 256 pixel pages one pixel apart`() {
        val array = TestGlyphAtlas.array()
        val atlas = DynamicGlyphAtlas(array)
        val glyphs = List(5) { atlas.add(100, 100) }
        assertEquals(listOf(0 to 0, 101 to 0, 0 to 101, 101 to 101, 0 to 0), glyphs.map(::corner))
        assertTrue(glyphs.take(4).all { it.texture === glyphs[0].texture })
        assertNotSame(glyphs[0].texture, glyphs[4].texture)
        assertEquals((100 - GlyphAtlas.UV_INSET) / PAGE_SIZE, glyphs[0].uvEnd.x, 1e-6f)
        assertEquals(GlyphAtlas.UV_INSET / PAGE_SIZE, glyphs[0].uvStart.x, 1e-6f)
    }

    @Test
    fun `only new and changed pages are uploaded`() {
        val array = TestGlyphAtlas.array()
        val atlas = DynamicGlyphAtlas(array)
        repeat(5) { atlas.add(100, 100) }
        assertEquals(emptyList<Any>(), array.written, "a glyph uploads nothing before the flush")
        array.flush()
        assertEquals(listOf(0, 1), array.added)
        // one upload per page, the first one covering all of it
        assertEquals(listOf(0 to 0, 1 to 0), array.written.map { it.first to it.second })
        assertTrue(array.written.all { it.third.size.x == PAGE_SIZE && it.third.size.y == PAGE_SIZE })

        array.flush()
        assertEquals(2, array.written.size, "an unchanged page is not uploaded again")

        // the next glyphs only go to the second page, so only its changed rows are uploaded
        atlas.add(10, 10)
        atlas.add(10, 20)
        array.flush()
        assertEquals(3, array.written.size)
        val (layer, y, rows) = array.written.last()
        assertEquals(1, layer)
        assertEquals(0, y)
        assertEquals(20, rows.size.y)
        assertEquals(listOf(0, 1), array.added)
    }

    @Test
    fun `uploads carry the glyph coverage at its place`() {
        val array = TestGlyphAtlas.array()
        val atlas = DynamicGlyphAtlas(array)
        atlas.add(3, 2, 0x10)
        array.flush()
        val second = atlas.add(2, 4, 0x80)
        array.flush()
        val (_, y, rows) = array.written.last()
        val (x, top) = corner(second)
        assertEquals(4, x)
        assertEquals(0x80, rows.getA(x, top - y))
        assertEquals(0x80, rows.getA(x + 1, top - y + 3))
        assertEquals(0x10, rows.getA(0, 0))
        assertEquals(0x00, rows.getA(3, 0), "the spacing column stays empty")
    }

    @Test
    fun `full pages are uploaded once and cleared pages not at all`() {
        val array = TestGlyphAtlas.array()
        val atlas = DynamicGlyphAtlas(array)
        repeat(4) { atlas.add(100, 100) }
        // the first page is full once the fifth glyph opens the second, and is still uploaded by the next flush
        atlas.add(100, 100)
        array.flush()
        assertEquals(listOf(0, 1), array.written.map { it.first })
        atlas.add(10, 10)
        array.flush()
        assertEquals(listOf(0, 1, 1), array.written.map { it.first }, "the full page is not uploaded again")

        // the glyphs of a cleared atlas are dropped before they are uploaded
        atlas.add(10, 10)
        atlas.clear()
        array.flush()
        assertEquals(3, array.written.size)
    }

    @Test
    fun `cleared atlases reuse their pages`() {
        val array = TestGlyphAtlas.array()
        val atlas = DynamicGlyphAtlas(array)
        val first = atlas.add(10, 10)
        array.flush()
        val epoch = atlas.epoch()
        atlas.clear()
        assertTrue(epoch != atlas.epoch())
        val again = atlas.add(10, 10, 0x40)
        array.flush()
        assertSame(first.texture, again.texture)
        assertEquals(listOf(0), array.added)
        val (layer, y, rows) = array.written.last()
        assertEquals(0 to 0, layer to y)
        assertEquals(PAGE_SIZE, rows.size.y, "a reused page is uploaded whole, without the dropped glyphs")
        assertEquals(0x40, rows.getA(0, 0))
        assertEquals(0, rows.getA(0, 10))
    }

    @Test
    fun `glyphs added from many threads do not overlap`() {
        val array = TestGlyphAtlas.array()
        val atlas = DynamicGlyphAtlas(array)
        val threads = 8
        val each = 300
        val barrier = CyclicBarrier(threads)
        val executor = Executors.newFixedThreadPool(threads)
        val added = try {
            (0 until threads).map { thread ->
                executor.submit<List<Pair<Int, TextureGlyph>>> {
                    barrier.await()
                    List(each) {
                        val id = thread * each + it
                        val coverage = id % 255 + 1
                        coverage to atlas.add(1 + id % 13, 1 + id % 17, coverage)
                    }
                }
            }.flatMap { it.get(1, TimeUnit.MINUTES) }
        } finally {
            executor.shutdownNow()
        }
        array.flush()

        val pages = added.map { it.second.texture }.distinct()
        assertEquals(pages.size, array.added.size)
        assertEquals(pages.size, array.written.size, "every page is uploaded exactly once")
        val owner = HashMap<Triple<Any, Int, Int>, Int>()
        for ((coverage, glyph) in added) {
            val (x, y) = corner(glyph)
            val layer = array.layers[glyph.texture]!!
            val (_, top, rows) = array.written.single { it.first == layer }
            assertEquals(0, top)
            assertEquals(PAGE_SIZE, rows.size.y)
            assertTrue(x + glyph.pixelWidth <= PAGE_SIZE && y + glyph.pixelHeight <= PAGE_SIZE)
            for (pixelY in y until y + glyph.pixelHeight) for (pixelX in x until x + glyph.pixelWidth) {
                assertFalse(owner.put(Triple(glyph.texture, pixelX, pixelY), coverage) != null, "two glyphs share pixel $pixelX, $pixelY")
                assertEquals(coverage, rows.getA(pixelX, pixelY))
            }
        }
    }
}
