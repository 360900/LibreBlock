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

package org.libreblock.gui.rendering.font.types.unicode.unihex

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.RasterizedCodePointRenderer
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.TestGlyphAtlas
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType.HexGlyph

/** A font packs the glyphs it draws, not all it has (the unihex fonts have over 100000) */
class UnihexGlyphPagesTest {
    private val missing = MissingGlyph.create(null)
    private val array = TestGlyphAtlas.array()
    private val atlas = DynamicGlyphAtlas(array)

    private fun load(data: String) = UnihexFontType.load(Int2ObjectOpenHashMap<HexGlyph>().apply { UnihexFontType.read(data.toByteArray(), this) }, emptyList(), atlas, missing)

    @Test
    fun `glyphs take pages when they are drawn`() {
        val font = load((0x4E00 until 0x5E00).joinToString("\n") { "${it.toString(16).uppercase()}:" + "FFFF".repeat(16) })
        val glyphs = font.codePoints.map { font[it] as GlyphRenderer }
        assertEquals(setOf(9.0f), glyphs.map { it.advance }.toSet())
        array.flush()
        assertEquals(emptyList<Int>(), array.added)
        assertEquals(0, font.sheets().size)

        val drawn = font[0x4E00] as RasterizedCodePointRenderer
        assertSame(drawn.texture, (font[0x4E01] as RasterizedCodePointRenderer).texture)
        array.flush()
        assertEquals(listOf(0), array.added)
        assertEquals(1, array.written.size)
        assertEquals(1, font.sheets().size)
    }

    @Test
    fun `the pixels of a drawn glyph are uploaded with the next flush`() {
        val glyph = load("298B:0000000E0808080808080808080E000E")['\u298B'.code] as GlyphRenderer
        assertEquals(3, glyph.pixelWidth)
        assertEquals(2.0f, glyph.advance)
        assertEquals(1.5f, glyph.right)
        glyph.texture
        array.flush()
        val pixels = array.written.single().third
        for (y in 0 until 3) for (x in 0 until 3) assertEquals(0, pixels.getA(x, y))
        assertEquals(listOf(0xFF, 0xFF, 0xFF), (0 until 3).map { pixels.getA(it, 3) })
        assertEquals(listOf(0xFF, 0, 0), (0 until 3).map { pixels.getA(it, 4) })
    }

    @Test
    fun `glyphs are drawn again after the atlas was cleared, and as the missing glyph once the font is closed`() {
        val font = load("0041:0000000018242442427E424242420000")
        val glyph = font['A'.code] as RasterizedCodePointRenderer
        glyph.texture
        array.flush()
        atlas.clear()
        glyph.texture
        array.flush()
        assertEquals(2, array.written.size)
        atlas.clear()
        font.close()
        assertSame(missing.texture, glyph.texture)
        array.flush()
        assertEquals(2, array.written.size)
    }
}
