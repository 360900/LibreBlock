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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.GlyphAtlas.Companion.UV_INSET
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.KUtil.toResourceLocation

/**
 * Every layer of a font texture array has the size of a glyph page, and pages smaller than their layer sit in its top left corner.
 * A glyph's uvs, once transformed for its page, address the pixels of the glyph in the layer the page lands in.
 */
class GlyphLayerTest {

    private fun page(width: Int, height: Int) = Texture(MemoryLoader { A8Buffer(Vec2i(width, height)) }, 0)

    private fun TestGlyphAtlas.PageArray.upload(pages: List<Texture>) {
        prepare(pages)
        swap(pages)
    }

    private fun DynamicGlyphAtlas.add(width: Int, height: Int) = add(width, height, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f) { _, _ -> 0xFF }

    private fun GlyphAtlas.add(width: Int, height: Int) = add(width, height, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f) { _, _ -> 0xFF }

    /** Asserts the uvs of [glyph] address its pixels from [x], [y] in a layer of [layer] pixels */
    private fun assertLayerPixels(glyph: TextureGlyph, x: Int, y: Int, layer: Int) {
        assertEquals(x + UV_INSET, glyph.uvStart.x * layer, 1e-3f, "left edge")
        assertEquals(y + UV_INSET, glyph.uvStart.y * layer, 1e-3f, "top edge")
        assertEquals(x + glyph.pixelWidth - UV_INSET, glyph.uvEnd.x * layer, 1e-3f, "right edge")
        assertEquals(y + glyph.pixelHeight - UV_INSET, glyph.uvEnd.y * layer, 1e-3f, "bottom edge")
    }

    @Test
    fun `load time pages are 256 pixels`() {
        assertEquals(256, GlyphAtlas.PAGE_SIZE)
        assertEquals(256, DynamicGlyphAtlas.PAGE_SIZE)
        val atlas = GlyphAtlas(null)
        atlas.add(10, 12)
        assertEquals(Vec2i(256), (atlas.pages.single().loader as MemoryLoader).loader().size)
    }

    @Test
    fun `glyphs of pages as large as their layer keep their uvs`() {
        val array = TestGlyphAtlas.array()
        val atlas = GlyphAtlas(null)
        val glyphs = List(2) { atlas.add(10, 12) }
        array.upload(atlas.pages)
        for (glyph in glyphs) glyph.updateArray()
        assertLayerPixels(glyphs[0], 0, 0, array.resolution)
        assertLayerPixels(glyphs[1], 11, 0, array.resolution)
    }

    @Test
    fun `glyphs of pages smaller than their layer are scaled to it`() {
        val array = TestGlyphAtlas.array()
        val small = page(16, 32)
        // a glyph at 8, 16 of its page
        val cell = TextureGlyph(small, Vec2f((8 + UV_INSET) / 16, (16 + UV_INSET) / 32), Vec2f((16 - UV_INSET) / 16, (32 - UV_INSET) / 32), 8.0f, 8, 16)
        array.upload(listOf(small, page(256, 256)))
        cell.updateArray()
        assertLayerPixels(cell, 8, 16, array.resolution)
    }

    @Test
    fun `256 pixel pages in larger layers are scaled to them`() {
        val array = TestGlyphAtlas.array(1024)
        val atlas = GlyphAtlas(null)
        val glyphs = List(2) { atlas.add(10, 12) }
        array.upload(atlas.pages)
        for (glyph in glyphs) glyph.updateArray()
        assertLayerPixels(glyphs[0], 0, 0, 1024)
        assertLayerPixels(glyphs[1], 11, 0, 1024)

        val dynamic = DynamicGlyphAtlas(array)
        assertLayerPixels(dynamic.add(7, 9), 0, 0, 1024)
    }

    @Test
    fun `pages larger than a layer are refused instead of cut off`() {
        val array = TestGlyphAtlas.array()
        assertThrows(IllegalArgumentException::class.java) { array.prepare(listOf(page(256, 257))) }
        assertThrows(IllegalArgumentException::class.java) { array.prepare(listOf(page(512, 128))) }
        assertEquals(emptyList<Int>(), array.layers.values.toList(), "no page of a refused upload is placed")
    }

    @Test
    fun `more pages than one array holds are split across arrays`() {
        val array = TestGlyphAtlas.array()
        val limit = ShaderTextureIds.MAX_LAYERS
        val pages = List(limit * 2 + 3) { page(1, 1) }
        array.prepare(pages)
        assertEquals(0 to 0, array.placed[pages[0]])
        assertEquals(0 to limit - 1, array.placed[pages[limit - 1]])
        assertEquals(1 to 0, array.placed[pages[limit]])
        assertEquals(2 to 2, array.placed[pages.last()])
        for ((index, page) in pages.withIndex()) {
            val id = page.renderData.shaderTextureId
            assertEquals(index / limit, ShaderTextureIds.array(id))
            assertEquals(index % limit, ShaderTextureIds.layer(id))
        }
    }

    @Test
    fun `bitmap font textures larger than a layer are split into pages that fit it`() {
        val array = TestGlyphAtlas.array()
        // a 64 x 1024 pixel sheet of 16 x 16 pixel cells, 4 to a row and 64 rows
        val sheet = RGBA8Buffer(Vec2i(64, 1024))
        for (y in 0 until 1024) sheet.setRGBA(0, y, 0xFF, 0xFF, 0xFF, 0xFF)
        val rows = List(64) { row -> IntArray(4) { 0x4E00 + row * 4 + it } }
        val atlas = GlyphAtlas(null, colored = true)
        val font = BitmapFontType.load(sheet, atlas, BitmapFontType.Definition("font/test.png".toResourceLocation(), 8, 7, rows), MissingGlyph.create(null))
        assertTrue(atlas.pages.size > 1)
        array.upload(atlas.pages)
        for (page in atlas.pages) assertTrue(page.size.x <= array.resolution && page.size.y <= array.resolution)
        font.postInit(SimpleLatch(0))
        // 15 cells of 17 pixels to a row and 15 rows to a page: the 226th cell opens the second page
        val first = font[0x4E00] as TextureGlyph
        val second = font[0x4E00 + 225] as TextureGlyph
        assertLayerPixels(first, 0, 0, array.resolution)
        assertLayerPixels(second, 0, 0, array.resolution)
        assertTrue(first.texture !== second.texture)
        assertEquals(1, array.layers[second.texture])
    }

    @Test
    fun `glyphs rendered on their first draw fill a whole layer`() {
        val array = TestGlyphAtlas.array()
        val atlas = DynamicGlyphAtlas(array)
        array.upload(listOf(page(256, 256), page(5, 8)))
        val first = atlas.add(10, 12)
        val second = atlas.add(7, 9)
        assertLayerPixels(first, 0, 0, array.resolution)
        assertLayerPixels(second, 11, 0, array.resolution)
        array.flush()
        assertEquals(2, array.layers[first.texture])
        val (_, _, rows) = array.written.single()
        assertEquals(Vec2i(array.resolution), rows.size)

        // after a reload the atlas starts over in the layers behind the new pages
        array.upload(listOf(page(128, 128)))
        atlas.epoch()
        val again = atlas.add(10, 12)
        assertLayerPixels(again, 0, 0, array.resolution)
        assertEquals(1, array.layers[again.texture])
    }
}
