/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.CopyToClipboardClickEvent
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.KUtil.toResourceLocation
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hit areas of text glyphs and the chat click target. */
class ChatHitTest {
    private val buffer = RGBA8Buffer(Vec2i(8, 8)).apply { setRGBA(4, 0, 0xFF, 0xFF, 0xFF, 0xFF) }
    private val ascii = BitmapFontType.load(buffer, Texture(MemoryLoader { buffer }), BitmapFontType.Definition("font/ascii.png".toResourceLocation(), 8, 7, listOf(intArrayOf('A'.code))), MissingGlyph.create(null))
    private val glyph = ascii['A'.code]!!
    private val space = EmptyFontType.of(' '.code to 4.0f)[' '.code]!!

    private fun hit(x: Float, y: Float, bold: Boolean = false, italic: Boolean = false, shadow: Boolean = true, glyph: CodePointRenderer = this.glyph) = TextLayout.hit(glyph, 10.0f, bold, italic, shadow, x, y)

    @Test
    fun `plain glyph covers its quad to the advance and the shadow below`() {
        assertTrue(hit(10.0f, 0.0f)); assertTrue(hit(15.9f, 8.9f))
        assertFalse(hit(9.9f, 4.0f)); assertFalse(hit(16.0f, 4.0f)); assertFalse(hit(12.0f, -0.1f)); assertFalse(hit(12.0f, 9.0f))
        assertFalse(hit(12.0f, 8.5f, shadow = false))
    }

    @Test
    fun `bold grows the area and italic shifts its left edge`() {
        assertTrue(hit(9.95f, -0.05f, bold = true)); assertTrue(hit(16.5f, 9.05f, bold = true)); assertFalse(hit(9.85f, 4.0f, bold = true))
        assertTrue(hit(9.0f, 4.0f, italic = true)); assertFalse(hit(8.9f, 4.0f, italic = true))
    }

    @Test
    fun `a glyph that draws nothing covers its advance and the line`() {
        assertTrue(hit(10.0f, 0.0f, glyph = space)); assertTrue(hit(13.9f, 8.9f, glyph = space))
        assertFalse(hit(14.0f, 4.0f, glyph = space)); assertFalse(hit(12.0f, 9.0f, glyph = space))
    }

    @Test
    fun `clicks take the last hit glyph with a click event`() {
        val plain = TextComponent("A")
        val link = TextComponent("A", clickEvent = CopyToClipboardClickEvent("x")).italic()
        var clicked: TextComponent? = null
        ChatLayout.hits(listOf(plain, link), 5.5f, 4.0f, { _, _ -> glyph }) { if (ChatLayout.clickable(it, false)) clicked = it }
        assertEquals(link, clicked)
        clicked = null
        ChatLayout.hits(listOf(link, plain), 5.5f, 4.0f, { _, _ -> glyph }) { if (ChatLayout.clickable(it, false)) clicked = it }
        assertEquals(link, clicked)
    }
}
