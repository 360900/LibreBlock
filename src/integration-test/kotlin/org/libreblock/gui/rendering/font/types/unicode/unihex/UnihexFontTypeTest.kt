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


package org.libreblock.gui.rendering.font.types.unicode.unihex

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType.HexGlyph
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.IOException

@Test(groups = ["font"])
class UnihexFontTypeTest {

    private fun read(data: String) = Int2ObjectOpenHashMap<HexGlyph>().apply { UnihexFontType.read(data.toByteArray(), this) }

    fun `read unihex`() {
        val chars = read("0E01DB:555580000001A2382241A238140588380001B31808A1913020A9BB100001AAAA\n298B:0000000E0808080808080808080E000E")

        assertEquals(chars.size, 2)
        val char = chars['⦋'.code]
        assertEquals(char.bits, 8)
        assertEquals(char.rows, intArrayOf(0x00, 0x00, 0x00, 0x0E, 0x08, 0x08, 0x08, 0x08, 0x08, 0x08, 0x08, 0x08, 0x08, 0x0E, 0x00, 0x0E).map { it shl 24 }.toIntArray())
        assertEquals(chars[0x0E01DB].bits, 16)
    }

    fun `empty read unihex`() {
        assertEquals(read("").size, 0)
        assertEquals(read("298B:0000000E0808080808080808080E000E\n").size, 1)
    }

    fun `strict lines`() {
        for (data in arrayOf("\n298B:0000000E0808080808080808080E000E", "298B:0000000E0808080808080808080E000E\n\n", "298b:0000000E0808080808080808080E000E", "298B:0000000E0808080808080808080E000E\r\n", "298B0000000E0808080808080808080E000E", "298B:0000000E0808080808080808080E00", "110000:0000000E0808080808080808080E000E", "98B:0000000E0808080808080808080E000E")) {
            assertThrows(IOException::class.java) { read(data) }
        }
    }

    fun `basic rasterizing`() {
        val atlas = GlyphAtlas(null, 16)
        val chars = read("298B:0000000E0808080808080808080E000E")
        val glyph = UnihexFontType.load(chars, emptyList(), atlas, MissingGlyph.create(null))['⦋'.code] as TextureGlyph

        assertEquals(glyph.pixelWidth, 3)
        assertEquals(glyph.advance, 2.0f)
        assertEquals(glyph.right, 1.5f)
        val buffer = atlas.pages.single().loader.let { (it as org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader).loader() }
        for (y in 0 until 3) for (x in 0 until 3) assertEquals(buffer.getA(x, y), 0)
        assertTrue(buffer.getA(0, 3) != 0 && buffer.getA(1, 3) != 0 && buffer.getA(2, 3) != 0)
        assertEquals(buffer.getA(0, 4), 0xFF)
        assertEquals(buffer.getA(1, 4), 0)
    }
}
