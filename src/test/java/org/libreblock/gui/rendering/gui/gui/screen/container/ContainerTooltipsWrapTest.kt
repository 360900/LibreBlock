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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tooltip and page wrapping follow the line splitting of rendering/text 42 (its test vectors, font T without the 1.5-unit i). */
class ContainerTooltipsWrapTest {
    private val advances = mapOf('a' to 5, 'c' to 5, 'b' to 3, 'e' to 4, ' ' to 4, 'w' to 9)
    private val measure = { text: ChatComponent -> text.message.sumOf { advances[it] ?: 6 } }

    private fun wrap(text: String, width: Int) = ContainerTooltips.wrapText(TextComponent(text), width, measure).map { it.message }

    @Test
    fun `rendering text 42 split vectors`() {
        assertEquals(listOf("aa", "aa", "aa"), wrap("aa aa aa", 10))
        assertEquals(listOf("aa", "a"), wrap("aaa", 10))
        assertEquals(listOf("a", "a", "a", "a"), wrap("aaaa", 0))
        assertEquals(listOf("w"), wrap("w", 5))
        assertEquals(listOf("w", "w"), wrap("ww", 5))
        assertEquals(listOf("a ", "b"), wrap("a  b", 9))
        assertEquals(listOf("ab", "ab", "ab"), wrap("abab ab", 10))
        assertEquals(listOf("a", "b"), wrap("a\nb", 10))
        assertEquals(listOf("a", ""), wrap("a\n", 10))
    }

    @Test
    fun `a word wider than the tooltip breaks inside the word`() {
        assertEquals(listOf("a".repeat(34), "a".repeat(6) + " bb"), wrap("a".repeat(40) + " bb", 170))
        val lines = ContainerTooltips.wrapText(TextComponent("日本語".repeat(20), color = ChatColors.GOLD), 170, measure)
        assertEquals(listOf(28, 28, 4), lines.map { it.message.length })
        assertEquals(listOf(ChatColors.GOLD, ChatColors.GOLD, ChatColors.GOLD), lines.map { (it as TextComponent).color })
    }
}
