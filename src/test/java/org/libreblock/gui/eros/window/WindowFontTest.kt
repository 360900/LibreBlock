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

package org.libreblock.gui.eros.window

import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowFontTest {
    private fun font(texts: String) = Font.createFont(Font.TRUETYPE_FONT, WindowFont.make(texts).inputStream()).deriveFont(WindowFont.PIXELS.toFloat())

    /** The letters [text] as the font draws them, a line for each row of pixels. */
    private fun draw(font: Font, text: String): List<String> {
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        graphics.font = font
        graphics.color = Color.WHITE
        graphics.drawString(text, 0, 14)
        graphics.dispose()
        return (0 until 16).map { y -> (0 until 16).joinToString("") { x -> if (image.getRGB(x, y) and 0xFF > 127) "#" else "." } }
    }

    @Test
    fun `the glyphs are those of the shipped font, to the pixel`() {
        val font = font("A日")
        val letter = """
            ........
            ........
            ........
            ........
            ...##...
            ..#..#..
            ..#..#..
            .#....#.
            .#....#.
            .######.
            .#....#.
            .#....#.
            .#....#.
            .#....#.
            ........
            ........
        """.trimIndent().lines().map { "$it........" }
        assertEquals(letter, draw(font, "A"))
        val metrics = BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics().getFontMetrics(font)
        assertEquals(8, metrics.stringWidth("A"))
        assertEquals(16, metrics.stringWidth("日"))
        assertEquals(16, metrics.ascent + metrics.descent)
    }

    @Test
    fun `it has the letters that are needed, and none that are more than their glyph`() {
        val font = font("äЖ日ש ع अ")
        assertTrue(font.canDisplayUpTo("äЖ日ש") < 0)
        for (text in listOf("ö", "A", "ع", "अ")) assertFalse(font.canDisplay(text[0]), text)
    }
}
