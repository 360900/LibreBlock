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

package org.libreblock.gui.rendering.entities.renderer.display

import org.junit.jupiter.api.Test
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.system.base.DepthFunctions
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Line breaking and display modes of text display entities. */
class TextDisplayLayoutTest {
    private val t = EmptyFontType.of('a'.code to 5.0f, 'b'.code to 3.0f, ' '.code to 4.0f, 'i'.code to 1.5f, 'w'.code to 9.0f)
    private val fonts = FontManager(Font(listOf(FontProvider(t)), MissingGlyph.create(null)))

    private fun lines(text: String, width: Int) = TextDisplayFeature.layout(TextComponent(text), width, fonts).message.split('\n')

    @Test
    fun `lines break at the last space and drop only that space`() {
        assertEquals(listOf("aa", "aa", "aa"), lines("aa aa aa", 10))
        assertEquals(listOf("a ", "b"), lines("a  b", 9))
        assertEquals(listOf("ab", "ab", "ab"), lines("abab ab", 10))
    }

    @Test
    fun `lines without a space break before the glyph that does not fit`() {
        assertEquals(listOf("aa", "a"), lines("aaa", 10))
        assertEquals(listOf("w", "w"), lines("ww", 5))
        assertEquals(listOf("iiiiii", "i"), lines("iiiiiii", 10))
    }

    @Test
    fun `polygon offset and see-through display modes`() {
        val offset = TextDisplayFeature.settings(false)
        assertTrue(offset.polygonOffset && offset.depthMask && offset.depth == DepthFunctions.GREATER_OR_EQUAL)
        assertEquals(1.0f to 10.0f, offset.polygonOffsetFactor to offset.polygonOffsetUnit)
        val seeThrough = TextDisplayFeature.settings(true)
        assertTrue(!seeThrough.polygonOffset && !seeThrough.depthMask && seeThrough.depth == DepthFunctions.ALWAYS)
    }

    @Test
    fun `styles continue across the break`() {
        val text = BaseComponent(listOf(TextComponent("aa"), TextComponent(" bb").bold()))
        val layout = TextDisplayFeature.layout(text, 12, fonts) as BaseComponent
        assertEquals("aa\nbb", layout.message)
        assertTrue(FormattingCodes.BOLD in (layout.parts.last() as TextComponent).formatting)
    }
}
