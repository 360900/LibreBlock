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

package org.libreblock.gui.rendering.font.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyPiece
import org.libreblock.data.text.KeybindContents
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.LegacyComponentReader
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.bidi.BidiUtil
import org.libreblock.data.text.bidi.VisualTextComponent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import java.util.UUID

class TextLayoutTest {
    private fun font(vararg advances: Pair<Int, Float>) = Font(listOf(FontProvider(EmptyFontType.of(*advances))), MissingGlyph.create(null))
    private val fonts = FontManager(font('a'.code to 5.0f, 'c'.code to 5.0f, 'b'.code to 3.0f, 'e'.code to 4.0f, ' '.code to 4.0f, 'i'.code to 1.5f, 'w'.code to 9.0f))

    private fun json(json: String) = ChatComponent.of(json)
    private fun width(text: String) = TextLayout.width(text, fonts)
    private fun split(text: ChatComponent, width: Float) = TextLayout.split(text, width, fonts).map { it.text.message }
    private fun split(text: String, width: Float) = split(TextComponent(text), width)

    @Test
    fun `string widths`() {
        assertEquals(13, width("aab"))
        assertEquals(12, width("a b"))
        assertEquals(10, TextLayout.width(TextComponent("ab").bold(), fonts))
        assertEquals(5, width("iii"))
        assertEquals(12, width("zz"))
        assertEquals(6, width("\uD800"))
    }

    @Test
    fun `legacy codes`() {
        assertEquals(10, width("§lab"))
        assertEquals(10, width("§Lab"))
        assertEquals(8, width("§xab"))
        assertEquals(8, width("ab§"))
    }

    @Test
    fun `plain strings keep quotes and are not JSON`() {
        assertEquals(20, width("\"ab\""))
        assertEquals("\"ab\"", TextLayout.raw("\"ab\"", false).message)
        assertEquals("""{"text":"ab"}""", TextLayout.raw("""{"text":"ab"}""", false).message)
    }

    @Test
    fun `raw strings merge neighbouring pieces with the same style`() {
        assertEquals(listOf("ab"), TextVisit.styledPieces(TextLayout.raw("§na§nb", false)).map { it.message })
        assertEquals(listOf("a", "b"), TextVisit.styledPieces(TextLayout.raw("§na§lb", false)).map { it.message })
    }

    @Test
    fun `color code clears formatting`() {
        val text = json("""{"text":"§cab","bold":true}""")
        val pieces = TextLayout.pieces(text)
        assertEquals("ab", pieces.joinToString("") { it.message })
        for (piece in pieces) {
            assertEquals(ChatColors.RED, piece.color)
            assertFalse(FormattingCodes.BOLD in piece.formatting)
        }
        assertEquals(8, TextLayout.width(text, fonts))
    }

    @Test
    fun `reset keeps the piece style`() {
        assertEquals(10, TextLayout.width(json("""{"text":"§rab","bold":true}"""), fonts))
        assertEquals(listOf("ab"), split(json("""{"text":"§rab","bold":true}"""), 8.0f))
        assertEquals(listOf("a", "b"), split(json("""{"text":"ab","bold":true}"""), 8.0f))
        assertEquals(listOf("a", "b"), split(json("""{"text":"§r§lab","bold":true}"""), 8.0f))
    }

    @Test
    fun `obfuscation does not change width`() {
        assertEquals(8, TextLayout.width(TextComponent("ab").obfuscate(), fonts))
    }

    @Test
    fun `unknown font uses the missing glyph for every code point`() {
        assertEquals(18, TextLayout.width(json("""{"text":"a b","font":"test:none"}"""), fonts))
    }

    @Test
    fun `sibling styles`() {
        val text = json("""{"text":"a","color":"red","extra":[{"text":"b","bold":true},{"text":"c","color":"blue"}]}""")
        val (a, b, c) = TextLayout.pieces(text)
        assertEquals(ChatColors.RED, a.color)
        assertFalse(FormattingCodes.BOLD in a.formatting)
        assertEquals(ChatColors.RED, b.color)
        assertTrue(FormattingCodes.BOLD in b.formatting)
        assertEquals(ChatColors.BLUE, c.color)
        assertFalse(FormattingCodes.BOLD in c.formatting)
        assertEquals(14, TextLayout.width(text, fonts))
    }

    @Test
    fun `visit limit`() {
        val text = BaseComponent(MutableList<ChatComponent>(70000) { TextComponent("a") })
        assertEquals(TextLayout.VISIT_LIMIT, TextLayout.pieces(text).size)
    }

    @Test
    fun `prefix and suffix by width`() {
        assertEquals("aa", TextLayout.prefix("aab", 10.0f, fonts))
        assertEquals("aab", TextLayout.prefix("aab", 13.0f, fonts))
        assertEquals("§", TextLayout.prefix("§lab", 10.0f, fonts))
        assertEquals("ab", TextLayout.suffix("aab", 8.0f, fonts))
    }

    @Test
    fun `split at spaces`() {
        assertEquals(listOf("aa", "aa", "aa"), split("aa aa aa", 10.0f))
        assertEquals(listOf("aa", "a"), split("aaa", 10.0f))
        assertEquals(listOf("a", "a", "a", "a"), split("aaaa", 0.0f))
        assertEquals(listOf("w"), split("w", 5.0f))
        assertEquals(listOf("w", "w"), split("ww", 5.0f))
        assertEquals(listOf("a ", "b"), split("a  b", 9.0f))
        assertEquals(listOf("ab", "ab", "ab"), split("abab ab", 10.0f))
        assertEquals(listOf("iiiiii", "i"), split("iiiiiii", 10.0f))
    }

    @Test
    fun `split keeps the style at the break`() {
        val lines = TextLayout.split(BaseComponent(TextComponent("aa"), TextComponent(" bb").bold()), 12.0f, fonts)
        assertEquals(listOf("aa", "bb"), lines.map { it.text.message })
        assertTrue(FormattingCodes.BOLD in (lines[1].text.parts.single() as TextComponent).formatting)
    }

    @Test
    fun `reset codes on a continued line return to the style at the break`() {
        fun lines(text: String, width: Float) = TextLayout.split(json(text), width, fonts).map { line -> line.text.parts.map { it as TextComponent } }
        fun colors(text: String, width: Float) = lines(text, width).map { line -> line.map { it.message to it.color } }

        assertEquals(listOf(listOf("aa" to ChatColors.RED), listOf("bb" to null)), colors("""{"text":"§raa bb","color":"red"}""", 10.0f))
        assertEquals(listOf(listOf("aa" to ChatColors.RED), listOf("bb" to ChatColors.RED, "c" to ChatColors.RED), listOf("cc" to null)), colors("""{"text":"§caa bb§rc cc"}""", 11.0f))
        assertEquals(listOf(listOf("a" to ChatColors.RED), listOf("b" to ChatColors.RED)), colors("""{"text":"a\n§rb","color":"red"}""", 100.0f))
        assertEquals(listOf(listOf("aa" to ChatColors.RED), listOf("bb" to ChatColors.GREEN)), colors("""{"text":"§raa §abb","color":"red"}""", 10.0f))
        assertEquals(listOf("aa" to ChatColors.RED, "bb" to ChatColors.RED), colors("""[{"text":"§raa","color":"red"},{"text":" "},{"text":"§rbb","color":"red"}]""", 10.0f).map { it.first() })

        val (first, second) = lines("""{"text":"§raa bb","bold":true,"font":"test:none","shadow_color":1,"insertion":"i"}""", 10.0f).map { it.single() }
        assertEquals(listOf(ResourceLocation("test", "none"), 1, "i"), listOf(first.font, first.shadowColor, first.insertion))
        assertTrue(FormattingCodes.BOLD in first.formatting)
        assertTrue(second.sameStyle(TextComponent()))

        val (_, kept) = lines("""{"text":"aa §r§lbb","italic":true,"color":"red","insertion":"i"}""", 10.0f).map { it.single() }
        assertEquals(listOf(ChatColors.RED, "i"), listOf(kept.color, kept.insertion))
        assertTrue(FormattingCodes.BOLD in kept.formatting && FormattingCodes.ITALIC in kept.formatting)
    }

    @Test
    fun `a detected link after a reset code stays clickable on a continued line`() {
        val lines = TextLayout.split(ChatComponent.of("§raa https://b.test c"), 20.0f, fonts)
        val pieces = lines.flatMap { line -> line.text.parts.map { it as TextComponent } }
        assertEquals("https://b.test", pieces.filter { it.clickEvent != null }.joinToString("") { it.message })
    }

    @Test
    fun `split at line feeds`() {
        assertEquals(listOf("a", "b"), split("a\nb", 100.0f))
        assertEquals(listOf("a", ""), split("a\n", 100.0f))
        assertEquals(listOf("", ""), split("\n", 100.0f))
        assertEquals(listOf("", "", ""), split("\n\n", 100.0f))
        assertEquals(emptyList<String>(), split("", 100.0f))
    }

    @Test
    fun `chat lines after a width break`() {
        val lines = TextLayout.split(TextComponent("aa aa aa"), 10.0f, fonts)
        assertEquals(listOf(false, true, true), lines.map { it.wrapped })
        assertEquals(listOf(false, true, false), TextLayout.split(TextComponent("aa aa\naa"), 10.0f, fonts).map { it.wrapped })
    }

    @Test
    fun `clip with ellipsis`() {
        val fonts = FontManager(font('a'.code to 5.0f, 'b'.code to 3.0f, '.'.code to 2.0f))
        val clipped = TextLayout.ellipsis(TextComponent("aab").bold(), 16.0f, fonts)
        val (a, dots) = clipped.parts.map { it as TextComponent }
        assertEquals("a", a.message)
        assertTrue(FormattingCodes.BOLD in a.formatting)
        assertEquals("...", dots.message)
        assertFalse(FormattingCodes.BOLD in dots.formatting)
    }

    @Test
    fun `contents not resolved by the server`() {
        val lang = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf("options.language.load_translations_failed" to "Loading translations failed"))
        assertEquals("@px", ChatComponent.of("""{"selector":"@p","extra":["x"]}""", translator = lang).message)
        assertEquals("x", ChatComponent.of("""{"score":{"name":"@p","objective":"o"},"extra":["x"]}""", translator = lang).message)
        assertEquals("foo.bar", ChatComponent.of("""{"keybind":"foo.bar"}""", translator = lang).message)
        assertEquals("Loading translations failed", ChatComponent.of("""{"keybind":"options.language.load_translations_failed"}""", translator = lang).message)
    }

    @Test
    fun `keybind of a known key mapping shows its bound key`() {
        val previous = KeybindContents.resolver
        KeybindContents.resolver = { if (it == "key.jump") "Space" else null }
        try {
            val lang = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf("key.jump" to "Jump"))
            assertEquals("Space", ChatComponent.of("""{"keybind":"key.jump"}""", translator = lang).message)
            assertEquals("foo.bar", ChatComponent.of("""{"keybind":"foo.bar"}""", translator = lang).message)
        } finally {
            KeybindContents.resolver = previous
        }
    }

    @Test
    fun `scrolling and centered labels`() {
        assertEquals(listOf(-40, -20, 0), listOf(0L, 5000L, 10000L).map { TextLayout.labelX(100, 0, 60, 30, it) })
        assertEquals(20 - 40 / 2, TextLayout.labelX(40, 0, 60, 10, 0L))
        assertEquals(93, TextLayout.centered(100, 15))
        assertEquals(85, TextLayout.rightAligned(100, 15))
        assertEquals(6, TextLayout.labelTop(0, 20))
    }

    @Test
    fun `hover tooltips`() {
        assertEquals(200, TextLayout.hoverWidth(320))
        assertEquals(427, TextLayout.hoverWidth(854))
        val lang = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf("gui.entity_tooltip.type" to "Type: %s", "entity.minecraft.pig" to "Pig"))
        val uuid = UUID(0x0123456789ABCDEFL, 0x0FEDCBA987654321L)
        val event = EntityHoverEvent(uuid, minecraft("pig"), TextComponent("Bob"))
        assertEquals("Bob\nType: Pig\n01234567-89ab-cdef-0fed-cba987654321", event.tooltip(lang).message)
        assertEquals("01234567-89ab-cdef-0fed-cba987654321", EntityHoverEvent(uuid, null, null).tooltip(lang).message)
        assertEquals("\nType: Pig\n01234567-89ab-cdef-0fed-cba987654321", EntityHoverEvent(uuid, minecraft("pig"), TextComponent("")).tooltip(lang).message)
    }

    @Test
    fun `hover tooltip lines after a full budget name`() {
        val lang = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf("gui.entity_tooltip.type" to "Type: %s", "entity.minecraft.pig" to "Pig"))
        val uuid = UUID(0x0123456789ABCDEFL, 0x0FEDCBA987654321L)
        val name = BaseComponent(List<ChatComponent>(TextVisit.MAX_PIECES + 1) { TextComponent("a") })
        val tooltip = EntityHoverEvent(uuid, minecraft("pig"), name).tooltip(lang)
        val expected = "a".repeat(TextVisit.MAX_PIECES) + "\nType: Pig\n01234567-89ab-cdef-0fed-cba987654321"
        assertEquals(expected, TextVisit.styledText(tooltip))
        assertEquals(expected, BidiUtil.visual(tooltip, rightToLeft = false).message)
        assertEquals(expected, TextLayout.split(tooltip, 1.0E9f, fonts).joinToString("\n") { TextVisit.styledText(it.text) })
    }

    @Test
    fun `hover tooltip keeps a dynamic name`() {
        var current = "Bob"
        val name = BaseComponent.dynamic({ current }) { TextComponent(current) }
        val tooltip = EntityHoverEvent(UUID(0L, 1L), null, name).tooltip(null)
        assertEquals("Bob\n00000000-0000-0000-0000-000000000001", tooltip.message)
        current = ""
        assertEquals("\n00000000-0000-0000-0000-000000000001", tooltip.message)
        current = "Alice"
        assertEquals("Alice\n00000000-0000-0000-0000-000000000001", tooltip.message)
    }

    @Test
    fun `wrapping and clipping budget each source piece once`() {
        val zero = { _: TextComponent, _: Int -> 0.0f }
        val one = { _: TextComponent, _: Int -> 1.0f }
        fun legacy(count: Int) = BaseComponent(List(count) { LegacyComponentReader.parse(null, "\u00A7ca\u00A7lbb") })

        val full = legacy(TextVisit.MAX_PIECES)
        val lines = TextLayout.split(full, 10.0f, zero)
        assertEquals(1, lines.size)
        assertEquals("abb".repeat(TextVisit.MAX_PIECES), TextVisit.styledText(lines.single().text))

        val wrapped = TextLayout.split(BaseComponent(List<ChatComponent>(TextVisit.MAX_PIECES) { TextComponent("cc") }), 1.0f, one)
        assertEquals(2 * TextVisit.MAX_PIECES, wrapped.size)
        assertEquals(TextVisit.MAX_PIECES, wrapped.sumOf { line -> line.text.parts.count { !(it as TextComponent).continuation } })

        val clipped = TextLayout.prefix(legacy(TextVisit.MAX_PIECES - 1), 3.0f * (TextVisit.MAX_PIECES - 1) - 1.0f, one)
        clipped += TextComponent(TextLayout.ELLIPSIS)
        assertEquals("abb".repeat(TextVisit.MAX_PIECES - 2) + "ab...", TextVisit.styledText(clipped))
    }

    @Test
    fun `visual order`() {
        val rtl = TextLayout.visualOrder(listOf(TextComponent("א(")), rightToLeft = true)
        assertEquals(")א", rtl.joinToString("") { it.message })
        assertTrue((rtl.single() as VisualTextComponent).rightToLeft)
        assertEquals("abc", TextLayout.visualOrder(listOf(TextComponent("abc")), rightToLeft = true).joinToString("") { it.message })
    }

    @Test
    fun `visit limit counts empty pieces before skipping them`() {
        val text = BaseComponent((List<ChatComponent>(TextLayout.VISIT_LIMIT) { EmptyPiece() } + TextComponent("a")).toMutableList())
        assertTrue(TextLayout.pieces(text).isEmpty())
        assertEquals(0, TextLayout.width(text, fonts))
    }

    @Test
    fun `marks and variation selectors count like any code point`() {
        val fonts = FontManager(font('a'.code to 6.0f, 0x0301 to 3.0f))
        assertEquals(9, TextLayout.width("a\u0301", fonts))
        assertEquals(12, TextLayout.width("a\uFE0F", fonts))
        assertEquals(12, TextLayout.width("a\u200D", fonts))
        assertEquals(12, TextLayout.width("a\uDB40\uDD00", fonts))
        assertEquals(listOf("a", "\u0301", "a"), TextLayout.split(TextComponent("a\u0301a"), 8.0f, fonts).map { it.text.message })
    }

    @Test
    fun `only the space is a place to break`() {
        for (blank in intArrayOf(0x00A0, 0x2003, 0x2009, 0x200B, 0x202F, 0x205F, 0x3000)) {
            val char = blank.toChar()
            assertEquals(listOf("aa$char", "aa"), split("aa${char}aa", 20.0f))
            assertEquals(listOf("a", "aa${char}a"), split("a aa${char}a", 22.0f))
            assertEquals(listOf("aa${char}aa"), split("aa${char}aa", 26.0f))
        }
    }
}
