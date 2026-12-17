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


package org.libreblock.gui.rendering.font.types.truetype

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyFontTextureArray
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.IOException

@Test(groups = ["font"])
class TrueTypeFontTypeTest {
    private val missing = MissingGlyph.create(null)
    private val font = TrueTypeFontTypeTest::class.java.getResourceAsStream("/font/boxes.ttf")!!.readAllBytes()
    private val array = RenderContext::class.java.allocate().let { context ->
        context::system.forceSet(DummyRenderSystem(context))
        DummyFontTextureArray(context)
    }

    private fun load(vararg data: Pair<String, Any>) = TrueTypeFontType.load(font, TrueTypeFontType.parse(mapOf("file" to "test:boxes.ttf", *data)), DynamicGlyphAtlas(array), missing)

    fun `loads mapped glyphs`() {
        val type = load()
        assertEquals(type.codePoints, setOf(' '.code, 'A'.code, 'B'.code))
        assertTrue(type[' '.code] is EmptyCodeRenderer)
        val glyph = type['A'.code] as GlyphRenderer
        assertTrue(glyph.advance in 6.0f..7.0f, "advance ${glyph.advance}")
        assertTrue(glyph.pixelWidth in 4..6 && glyph.pixelHeight in 7..9, "size ${glyph.pixelWidth}x${glyph.pixelHeight}")
        assertEquals(glyph.oversample, 1.0f)
        assertEquals(glyph.boldOffset, 1.0f)
    }

    fun `oversample and shift`() {
        val plain = load()['B'.code] as GlyphRenderer
        val glyph = load("oversample" to 2.0, "shift" to listOf(1.0, 2.0))['B'.code] as GlyphRenderer
        assertEquals(glyph.oversample, 2.0f)
        assertEquals(glyph.advance, plain.advance, 0.5f)
        assertEquals(glyph.left, plain.left + 1.0f, 0.5f)
        assertEquals(glyph.top, plain.top + 2.0f, 0.5f)
    }

    fun `skipped code points`() {
        assertNull(load("skip" to listOf("A", "B"))['A'.code])
    }

    fun `not a true type font`() {
        assertThrows(IOException::class.java) { TrueTypeFontType.load(ByteArray(64), TrueTypeFontType.parse(mapOf("file" to "test:a.ttf")), DynamicGlyphAtlas(array), missing) }
    }
}
