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

package org.libreblock.gui.rendering.gui.gui.screen.credits

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsContent.Line
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CreditsContentTest {
    private val wrap = { text: String -> CreditsContent.wrap(text, CreditsContent.WRAP_WIDTH) { it.replace(Regex("§."), "").length * 6 } }

    @Test
    fun `first obfuscation token of a poem draws six characters`() {
        val random = Random(CreditsContent.SEED)
        assertEquals("a§f§kXXXXXXb", CreditsContent.obfuscate("a§f§k§a§bb", Random(CreditsContent.SEED)))
        assertEquals(3, Random(CreditsContent.SEED).nextInt(4))
        val seed = (CreditsContent.SEED xor 0x5DEECE66DL) and ((1L shl 48) - 1)
        assertEquals(0xD5D89F6B41F1L, (seed * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1))
        val two = CreditsContent.obfuscate("§f§k§a§b §f§k§a§b", random)
        assertEquals("§f§kXXXXXX §f§k" + "X".repeat(3 + Random(CreditsContent.SEED).apply { nextInt(4) }.nextInt(4)), two)
    }

    @Test
    fun `poem lines wrap and get one empty line each`() {
        val lines = CreditsContent.poem("PLAYERNAME is here\n\n" + "word ".repeat(60).trim(), "Tester", wrap)
        assertEquals(Line("Tester is here"), lines[0])
        assertEquals(Line.EMPTY, lines[1])
        assertEquals(Line.EMPTY, lines[2])
        val wrapped = lines.drop(3).takeWhile { it.text.isNotEmpty() }
        assertEquals(wrap("word ".repeat(60).trim()).size, wrapped.size)
        assertEquals(8, wrapped.size)
        assertEquals(3 + wrapped.size + 1 + 8, lines.size)
    }

    @Test
    fun `a poem file's final line break adds no line`() {
        assertEquals(listOf(Line("a"), Line.EMPTY, Line.EMPTY) + List(8) { Line.EMPTY }, CreditsContent.poem("a\n\n", "Tester Two", wrap))
        assertEquals(CreditsContent.poem("a\r\nb", "Tester Two", wrap), CreditsContent.poem("a\nb\n", "Tester Two", wrap))
    }

    @Test
    fun `player name replacement uses regex replacement syntax`() {
        assertEquals("a\$b", CreditsContent.poem("PLAYERNAME", "a\\\$b", wrap)[0].text)
        assertThrows<IndexOutOfBoundsException> { CreditsContent.poem("PLAYERNAME", "a\$1", wrap) }
    }

    @Test
    fun `wrapped lines carry their formatting`() {
        val lines = wrap("§3" + "word ".repeat(60).trim())
        assertEquals("§3", lines[1].substring(0, 2))
        assertEquals(emptyList(), wrap(""))
    }

    @Test
    fun `credits json layout`() {
        val json = listOf(mapOf("section" to "S", "disciplines" to listOf(
            mapOf("discipline" to "D", "titles" to listOf(mapOf("title" to "T", "names" to listOf("A", "B")))),
            mapOf("discipline" to "", "titles" to listOf(mapOf("title" to "U", "names" to emptyList<String>()))),
        )))
        val rule = Line("============", centered = true)
        assertEquals(listOf(
            rule, Line("S", true, CreditsContent.YELLOW), rule, Line.EMPTY, Line.EMPTY,
            Line("D", true, CreditsContent.YELLOW), Line.EMPTY, Line.EMPTY,
            Line("T", color = CreditsContent.GRAY), Line("           A"), Line("           B"), Line.EMPTY, Line.EMPTY,
            Line("U", color = CreditsContent.GRAY), Line.EMPTY, Line.EMPTY,
        ), CreditsContent.credits(json))
    }

    @Test
    fun `narrated poem lines are whole, without formatting and each followed by an empty entry`() {
        val narration = ArrayList<String>()
        CreditsContent.poem("§3PLAYERNAME " + "word ".repeat(60).trim() + "\n\n§f§k§a§b", "Tester", wrap, narration)
        assertEquals(listOf("Tester " + "word ".repeat(60).trim(), "", "", "", "XXXXXX", ""), narration)
    }

    @Test
    fun `credits narrate all texts but the rules`() {
        val narration = ArrayList<String>()
        CreditsContent.credits(listOf(mapOf("section" to "S", "disciplines" to listOf(
            mapOf("discipline" to "D", "titles" to listOf(mapOf("title" to "T", "names" to listOf("A", "B")))),
            mapOf("discipline" to "", "titles" to listOf(mapOf("title" to "U", "names" to emptyList<String>()))),
        ))), narration)
        assertEquals(listOf("S", "D", "T", "A", "B", "U"), narration)
    }

    @Test
    fun `scroll advances by game delta ticks`() {
        assertEquals(11.0f, CreditsContent.scroll(10.0f, 2.0f, 0.5f), 1.0e-6f)
        assertEquals(0.0f, CreditsContent.scroll(1.0f, -2.0f, 0.5f), 1.0e-6f)
    }

    @Test
    fun `scroll speed`() {
        assertEquals(-17.5f, CreditsContent.speed(0.5f, -1, speedup = true, controls = 2))
        assertEquals(0.75f, CreditsContent.speed(0.75f, 1, speedup = false, controls = 1))
        assertEquals(2.5f, CreditsContent.speed(0.5f, 1, speedup = true, controls = 0))
        assertEquals(10.0f, CreditsContent.speed(0.5f, 1, speedup = true, controls = 1))
    }

    @Test
    fun `last line pins and culls by its unpinned position`() {
        assertEquals(114.0f, CreditsContent.lineY(9, 10, 400.0f, 240))
        assertEquals(98.0f, CreditsContent.lineY(8, 10, 400.0f - 12.0f, 240))
        assertNull(CreditsContent.lineY(9, 10, 518.0f, 240))
        assertEquals(114.0f, CreditsContent.lineY(9, 10, 517.0f, 240))
        assertEquals(false, CreditsContent.finished(624.0f, 10, 240))
        assertEquals(true, CreditsContent.finished(625.0f, 10, 240))
        assertNull(CreditsContent.lineY(0, 10, 0.0f, 240))
    }
}
