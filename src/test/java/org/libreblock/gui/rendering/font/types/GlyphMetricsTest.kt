/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntOpenHashSet
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.truetype.TrueTypeFontType
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType.HexGlyph
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType.SizeOverride
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.KUtil.toResourceLocation
import java.io.IOException

class GlyphMetricsTest {
    private val missing = MissingGlyph.create(null)

    private fun GlyphRenderer.quad() = floatArrayOf(left, right, top, bottom)

    private fun bitmap(lastColumn: Int): TextureGlyph {
        val buffer = RGBA8Buffer(Vec2i(128, 128))
        for (x in 0..lastColumn) buffer.setRGBA(x, 3, 0xFF, 0xFF, 0xFF, 0xFF)
        val rows = List(16) { row -> IntArray(16) { 0x100 + row * 16 + it } }
        val font = BitmapFontType.load(buffer, Texture(MemoryLoader { buffer }), BitmapFontType.Definition("font/test.png".toResourceLocation(), 8, 7, rows), missing)
        return font[0x100] as TextureGlyph
    }

    @Test
    fun `bitmap glyph`() {
        val glyph = bitmap(4)
        assertEquals(8, glyph.pixelWidth)
        assertEquals(1.0f, glyph.oversample)
        assertEquals(6.0f, glyph.advance)
        assertEquals(7.0f, glyph.advance + glyph.boldOffset)
        assertArrayEquals(floatArrayOf(0.0f, 8.0f, 0.0f, 8.0f), glyph.quad())
    }

    @Test
    fun `transparent bitmap cell`() = assertEquals(1.0f, bitmap(-1).advance)

    @Test
    fun `scaled bitmap advances`() {
        assertEquals(listOf(6, 6, 7), listOf(9, 10, 11).map { BitmapFontType.advance(it, 0.5f) })
    }

    @Test
    fun `bitmap ascent above height`() {
        assertThrows(FontCodecException::class.java) { BitmapFontType.parse(mapOf("file" to "a:b.png", "height" to 8, "ascent" to 9, "chars" to listOf("a"))) }
        assertThrows(FontCodecException::class.java) { BitmapFontType.parse(mapOf("file" to "a:b.png", "ascent" to 7, "chars" to listOf("ab", "c"))) }
        assertThrows(FontCodecException::class.java) { BitmapFontType.parse(mapOf("file" to "a:b.png", "ascent" to 7, "chars" to listOf(""))) }
    }

    @Test
    fun `oversized glyphs are missing`() {
        val buffer = RGBA8Buffer(Vec2i(300, 10))
        val font = BitmapFontType.load(buffer, Texture(MemoryLoader { buffer }), BitmapFontType.Definition("font/test.png".toResourceLocation(), 8, 7, listOf(intArrayOf('a'.code))), missing)
        assertSame(missing, font['a'.code])
        assertSame(missing, TestGlyphAtlas.with { TrueTypeFontType.glyph(10.0f, 0, 0, 300, 10, 1.0f, it, missing) { _, _ -> 0 } })
        assertEquals(6.0f, missing.advance)
        assertArrayEquals(floatArrayOf(0.0f, 5.0f, 0.0f, 8.0f), missing.quad())
    }

    @Test
    fun `true type metrics`() {
        assertEquals(22, TrueTypeFontType.pixelsPerEm(11.0f, 2.0f))
        assertArrayEquals(intArrayOf(128, 256), TrueTypeFontType.shift(1.0f, -2.0f, 2.0f))
        val advance = TrueTypeFontType.advance(704, 2.0f)
        assertEquals(5.5f, advance)
        val glyph = TestGlyphAtlas.with { TrueTypeFontType.glyph(advance, 1, 15, 10, 16, 2.0f, it, missing) { _, _ -> 0xFF } } as TextureGlyph
        assertEquals(6.5f, glyph.advance + glyph.boldOffset)
        assertEquals(1.0f, glyph.shadowOffset)
        assertArrayEquals(floatArrayOf(0.5f, 5.5f, -0.5f, 7.5f), glyph.quad())
    }

    @Test
    fun `empty true type glyph`() {
        assertEquals(EmptyCodeRenderer(4.0f), TestGlyphAtlas.with { TrueTypeFontType.glyph(TrueTypeFontType.advance(512, 2.0f), 0, 0, 0, 16, 2.0f, it, missing) { _, _ -> 0 } })
    }

    @Test
    fun `true type definition`() {
        val definition = TrueTypeFontType.parse(mapOf("file" to "a:b.ttf", "skip" to listOf("ab", "c")))
        assertEquals(11.0f, definition.size)
        assertEquals(1.0f, definition.oversample)
        assertEquals(IntOpenHashSet.of('a'.code, 'b'.code, 'c'.code), definition.skip)
        assertThrows(FontCodecException::class.java) { TrueTypeFontType.parse(mapOf("file" to "a:b.ttf", "shift" to listOf(0, 513))) }
    }

    private fun unihex(line: String, overrides: List<SizeOverride> = emptyList()): GlyphRenderer {
        val glyphs = Int2ObjectOpenHashMap<HexGlyph>()
        UnihexFontType.read(line.toByteArray(), glyphs)
        return UnihexFontType.load(glyphs, overrides, GlyphAtlas(null), missing)[glyphs.keys.first()] as GlyphRenderer
    }

    @Test
    fun `unihex glyph`() {
        val glyphs = Int2ObjectOpenHashMap<HexGlyph>()
        UnihexFontType.read("0041:0000000018242442427E424242420000".toByteArray(), glyphs)
        var mask = 0
        for (row in glyphs['A'.code].rows) mask = mask or row
        assertEquals(0x7E000000, mask)
        assertArrayEquals(intArrayOf(1, 6), UnihexFontType.bounds('A'.code, glyphs['A'.code], emptyList()))

        val glyph = unihex("0041:0000000018242442427E424242420000")
        assertEquals(6, glyph.pixelWidth)
        assertEquals(4.0f, glyph.advance)
        assertEquals(4.5f, glyph.advance + glyph.boldOffset)
        assertEquals(0.5f, glyph.shadowOffset)
        assertEquals(3.0f, glyph.right - glyph.left)
        assertEquals(8.0f, glyph.bottom - glyph.top)
        assertEquals(0.0f, glyph.top)
    }

    @Test
    fun `odd unihex width`() {
        val glyph = unihex("0041:00000000828282828282828282820000")
        assertEquals(7, glyph.pixelWidth)
        assertEquals(4.0f, glyph.advance)
        assertEquals(3.5f, glyph.right)
    }

    @Test
    fun `blank unihex glyphs`() {
        val narrow = unihex("0020:" + "0".repeat(32))
        assertEquals(9, narrow.pixelWidth)
        assertEquals(5.0f, narrow.advance)
        val wide = unihex("3000:" + "0".repeat(64))
        assertEquals(17, wide.pixelWidth)
        assertEquals(9.0f, wide.advance)
    }

    @Test
    fun `unihex size overrides`() {
        val overrides = UnihexFontType.parseOverrides(mapOf("size_overrides" to listOf(mapOf("from" to "a", "to" to "c", "left" to 0, "right" to 15), mapOf("from" to "b", "to" to "d", "left" to 0, "right" to 7))))
        val glyph = unihex("0062:0000000018242442427E424242420000", overrides)
        assertEquals(16, glyph.pixelWidth)
        assertEquals(9.0f, glyph.advance)
        assertThrows(FontCodecException::class.java) { UnihexFontType.parseOverrides(mapOf("size_overrides" to listOf(mapOf("from" to "a", "to" to "a", "left" to 0, "right" to 15)))) }
    }

    @Test
    fun `strict unihex lines`() {
        assertThrows(IOException::class.java) { UnihexFontType.read("004a:0000000018242442427E424242420000".toByteArray(), Int2ObjectOpenHashMap()) }
        assertThrows(IOException::class.java) { UnihexFontType.read("0041:0000000018242442427E424242420000\r\n".toByteArray(), Int2ObjectOpenHashMap()) }
    }
}
