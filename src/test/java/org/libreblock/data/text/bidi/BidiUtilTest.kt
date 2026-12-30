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


package org.libreblock.data.text.bidi

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.bidi.BidiUtil.VisualChar
import org.libreblock.data.text.formatting.color.ChatColors

class BidiUtilTest {

    private fun text(pieces: List<VisualChar<*>>) = pieces.joinToString("") { String(Character.toChars(it.codePoint)) }

    private fun visual(text: String, rightToLeft: Boolean) = text(BidiUtil.visual(listOf(text to Unit), rightToLeft))

    @Test
    fun `latin stays`() {
        assertEquals("abc", visual("abc", false))
        assertEquals("abc", visual("abc", true))
    }

    @Test
    fun `right to left run is reversed and mirrored`() = assertEquals(")א", visual("א(", false))

    @Test
    fun `paragraph direction without strong characters`() {
        assertEquals("!123", visual("123!", true))
        assertEquals("123!", visual("123!", false))
    }

    @Test
    fun `styled right to left runs`() {
        val chars = BidiUtil.visual(listOf("א" to "red", "ב" to "blue"), true)
        assertEquals(listOf(VisualChar('ב'.code, "blue", 0), VisualChar('א'.code, "red", 0)), chars)
    }

    @Test
    fun `lam alef shifts the following styles`() {
        val chars = BidiUtil.visual(listOf("a" to "red", "لا" to "blue", "b" to "green"), false)
        assertEquals(listOf(VisualChar('a'.code, "red", 0), VisualChar(0xFEFB, "blue", 0), VisualChar('b'.code, "blue", 0)), chars)
    }

    @Test
    fun `a style border inside a surrogate pair leaves two lone halves`() {
        // the ligature moves the borders by one
        val split = BidiUtil.visual(listOf("a" to "red", "لا" to "blue", "\uD83D\uDE00" to "green", "\uD83D\uDE00" to "red"), false)
        val expected = listOf(
            VisualChar('a'.code, "red", 0),
            VisualChar(0xFEFB, "blue", 0), VisualChar(0xFFFD, "blue", 0),
            VisualChar(0xFFFD, "green", 0), VisualChar(0xFFFD, "green", 1),
            VisualChar(0xFFFD, "red", 0),
        )
        assertEquals(expected, split)
    }

    @Test
    fun `Arabic shaping joins across style boundaries`() {
        val joined = BidiUtil.visual(listOf("ب" to "red", "ب" to "blue"), false)
        assertEquals(listOf(VisualChar(0xFE90, "blue", 0), VisualChar(0xFE91, "red", 0)), joined)
        val ligature = BidiUtil.visual(listOf("ل" to "red", "ا" to "blue"), false)
        assertEquals(listOf(VisualChar(0xFEFB, "red", 0)), ligature)
        val following = BidiUtil.visual(listOf("ل" to "red", "ا" to "blue", "ب" to "green"), false)
        assertEquals(listOf(VisualChar(0xFE8F, "blue", 0), VisualChar(0xFEFB, "red", 0)), following)
    }

    @Test
    fun `surrogates in right to left runs`() {
        val chars = BidiUtil.visual(listOf("𐤀𐤁" to "s"), false) // phoenician letters are right to left
        assertEquals(listOf(VisualChar(0x10901, "s", 2), VisualChar(0x10900, "s", 0)), chars)
        assertEquals("�", visual("\uD800", false))
    }

    @Test
    fun `pre reload skips bidi`() = assertEquals("א(", text(BidiUtil.logical(listOf("א(" to Unit))))

    @Test
    fun `visual and logical read at most the piece budget`() {
        val pieces = List(BidiUtil.MAX_PIECES + 1) { "a" to it }
        assertEquals(BidiUtil.MAX_PIECES, BidiUtil.visual(pieces, true).size)
        assertEquals(BidiUtil.MAX_PIECES, BidiUtil.logical(pieces).size)
    }

    @Test
    fun `continuation pieces take no budget slot`() {
        val pieces = List(BidiUtil.MAX_PIECES) { "a" to TextComponent("a") } + ("b" to TextComponent("b").apply { continuation = true }) + ("c" to TextComponent("c"))
        assertEquals("a".repeat(BidiUtil.MAX_PIECES) + "b", text(BidiUtil.visual(pieces, false)))
        assertEquals("a".repeat(BidiUtil.MAX_PIECES) + "b", text(BidiUtil.logical(pieces)))
        val leading = listOf("x" to TextComponent("x").apply { continuation = true }) + List(BidiUtil.MAX_PIECES) { "a" to TextComponent("a") }
        assertEquals(BidiUtil.MAX_PIECES, BidiUtil.visual(leading, false).size)
    }

    @Test
    fun `raw strings`() {
        assertEquals("א(", BidiUtil.reorder("א(", false))
        assertEquals("لا", BidiUtil.reorder("لا", false))
        assertEquals(")א", BidiUtil.reorder("א(", true))
        assertEquals("\uFEFB", BidiUtil.reorder("لا", true))
    }

    @Test
    fun components() {
        val red = TextComponent("א").color(ChatColors.RED)
        val blue = TextComponent("ב").color(ChatColors.BLUE)
        assertEquals(BaseComponent(TextComponent("ב").color(ChatColors.BLUE), TextComponent("א").color(ChatColors.RED)), BidiUtil.visual(BaseComponent(red, blue), true))
        val latin = BaseComponent(TextComponent("a"), TextComponent("b"))
        val visual = BidiUtil.visual(latin, false)
        assertEquals("ab", visual.message)
        assertEquals(listOf("ab"), TextVisit.styledPieces(visual).map { it.message })
    }

    @Test
    fun `same style pieces merge in left to right text`() {
        val red = ChatColors.RED
        val same = BaseComponent(TextComponent("ab", color = red).underline(), TextComponent("cd", color = red).underline())
        assertEquals(listOf("abcd"), TextVisit.styledPieces(BidiUtil.visual(same, false)).map { it.message })
        val different = BaseComponent(TextComponent("ab").underline(), TextComponent("cd").bold().underline())
        assertEquals(listOf("ab", "cd"), TextVisit.styledPieces(BidiUtil.visual(different, false)).map { it.message })
    }

    @Test
    fun `visual text is not reordered again`() {
        val visual = BidiUtil.visual(BaseComponent(TextComponent("x "), TextComponent("אב").color(ChatColors.RED)), false) as BaseComponent
        assertSame(visual, BidiUtil.visual(visual, false))
        val line = BaseComponent(*visual.parts.map { (it as TextComponent).copy(message = it.message) }.toTypedArray())
        assertSame(line, BidiUtil.visual(line, false))
        assertEquals("x בא", line.message)
    }

    @Test
    fun `sprites alone are reordered in a right to left language`() {
        val stone = ObjectComponent(ObjectComponent.AtlasSprite(minecraft("blocks"), minecraft("block/stone")), "stone")
        val dirt = ObjectComponent(ObjectComponent.AtlasSprite(minecraft("blocks"), minecraft("block/dirt")), "dirt")
        fun sprites(rightToLeft: Boolean) = TextVisit.styledPieces(BidiUtil.visual(BaseComponent(stone, dirt), rightToLeft)).map { (it as ObjectComponent).sprite }
        assertEquals(listOf(stone.sprite, dirt.sprite), sprites(false))
        assertEquals(listOf(dirt.sprite, stone.sprite), sprites(true))
    }

    @Test
    fun `the same sprite instance twice stays two glyphs`() {
        val stone = ObjectComponent(ObjectComponent.AtlasSprite(minecraft("blocks"), minecraft("block/stone")), "stone")
        fun glyphs(pieces: List<TextComponent>, rightToLeft: Boolean) = BidiUtil.visualPieces(pieces, rightToLeft).map { if (it is ObjectComponent) "#" else it.message }
        for (rightToLeft in listOf(false, true)) {
            assertEquals(listOf("#", "#"), glyphs(listOf(stone, stone), rightToLeft))
            assertEquals(listOf("#", "#", "#"), glyphs(listOf(stone, stone, stone), rightToLeft))
        }
        assertEquals(listOf("ב", "#", "#", "א"), glyphs(listOf(TextComponent("א"), stone, stone, TextComponent("ב")), true))
        assertEquals(listOf("ב", "#", "#", "א"), glyphs(listOf(TextComponent("א"), stone, stone, TextComponent("ב")), false))
        assertEquals(2, TextVisit.styledPieces(BidiUtil.merge(BaseComponent(stone, stone))).size)
    }

    @Test
    fun `split lines keep their font`() {
        val font = ResourceLocation.of("minecraft:alt")
        assertEquals(font, TextComponent("ab", font = font).copy(message = "a").font)
    }

    @Test
    fun `bidi runs split on every style field including font`() {
        val alt = ResourceLocation.of("minecraft:alt")
        val plain = TextComponent("x")
        val other = TextComponent("x", font = alt)
        val chars = BidiUtil.visual(listOf("a" to plain, "a" to other), false)
        assertEquals(listOf(null, alt), chars.map { (it.style as TextComponent).font })

        val pieces = BidiUtil.visualPieces(listOf(TextComponent("a"), TextComponent("b", font = alt)), false)
        assertEquals(listOf("a", "b"), pieces.map { it.message })
        assertEquals(listOf(null, alt), pieces.map { it.font })

        val merged = BidiUtil.visualPieces(listOf(TextComponent("a", color = ChatColors.RED), TextComponent("b", color = ChatColors.RED)), false)
        assertEquals(listOf("ab"), merged.map { it.message })
    }

    private fun <S> both(pieces: List<Pair<String, S>>): Pair<List<Pair<VisualChar<S>, Boolean>>, List<Pair<VisualChar<S>, Boolean>>> {
        val logical: MutableList<Pair<VisualChar<S>, Boolean>> = ArrayList()
        val bidi: MutableList<Pair<VisualChar<S>, Boolean>> = ArrayList()
        BidiUtil.visualLogical(pieces) { char, rtl -> logical += char to rtl }
        BidiUtil.visualBidi(pieces, false) { char, rtl -> bidi += char to rtl }
        return logical to bidi
    }

    @Test
    fun `left to right text without bidi pass matches it`() {
        var checked = 0
        for (codePoint in 0..0x10FFFF) {
            if (codePoint in 0xD800..0xDFFF || !Character.isDefined(codePoint)) continue
            val char = String(Character.toChars(codePoint))
            if (BidiUtil.needsBidi(char)) continue
            checked++
            for (pieces in listOf(listOf(char to 0), listOf("a$char" to 0, "${char}1 b" to 0, char to 1, "c\n$char" to 1))) {
                val (logical, bidi) = both(pieces)
                assertEquals(bidi, logical, "U+%04X".format(codePoint))
            }
        }
        assert(checked > 1000)
        val (logical, bidi) = both(listOf("ab\uD800c" to "red", "\uDC00 \uD83D\uDE00d" to "red", "e\n\u2029f" to "blue", "" to "red", "g" to "red"))
        assertEquals(bidi, logical)
        assertEquals(true, BidiUtil.needsBidi("a\u05D0"))
        assertEquals(true, BidiUtil.needsBidi("1\u0660"))
        assertEquals(true, BidiUtil.needsBidi("a\u202Eb"))
        assertEquals(true, BidiUtil.needsBidi("a\u064B"))
        assertEquals(false, BidiUtil.needsBidi("Hello, world! 1.5% \u00E9"))
    }

    @Test
    fun `a right to left mark comes to the left of its letter`() = assertEquals("\u05B8\u05D0", visual("\u05D0\u05B8", false))

    @Test
    fun `marks are not composed or reordered left to right`() {
        assertEquals("e\u0301", visual("e\u0301", false))
        assertEquals("\u0E01\u0E34", visual("\u0E01\u0E34", false))
        assertEquals("\u0915\u093F", visual("\u0915\u093F", false))
    }
}
