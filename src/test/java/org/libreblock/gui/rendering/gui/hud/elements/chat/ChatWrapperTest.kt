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

import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.commands.CommandCheck
import org.libreblock.data.chat.ChatText
import org.libreblock.data.chat.ChatTrust
import org.libreblock.data.text.LegacyComponentReader
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyPiece
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.bidi.BidiUtil
import org.libreblock.data.text.events.click.CopyToClipboardClickEvent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.chat.ChatHistory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.ChatTag
import org.libreblock.util.KUtil.toResourceLocation
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of spec ui/chat for wrapping, storage, drawing and the chat screen. */
class ChatWrapperTest {
    private val advance = ChatWrapper.Advance { codePoint, style -> ChatWrapper.boldAdvance(if (codePoint == ' '.code) 4.0f else 6.0f, style) }

    private fun wrap(text: String, limit: Int) = ChatWrapper.wrap(TextComponent(text), limit, advance)

    private fun width(line: ChatWrapper.Line) = line.pieces.sumOf { piece -> piece.message.sumOf { if (it == ' ') 4.0 else 6.0 } }.toInt()

    @Test
    fun `colors off and zero advance keep every piece of a full budget`() {
        val text = BaseComponent(List(TextVisit.MAX_PIECES) { LegacyComponentReader.parse(null, "\u00A7ca\u00A7lb") })
        val zero = ChatWrapper.Advance { _, _ -> 0.0f }
        for (source in listOf(text, ChatText.withoutColors(text))) {
            val line = ChatWrapper.wrap(source, 10, zero).single()
            assertEquals("ab".repeat(TextVisit.MAX_PIECES), TextVisit.styledText(line.component()))
        }
        val stripped = ChatText.withoutColors(text)
        assertEquals("ab".repeat(TextVisit.MAX_PIECES), TextVisit.styledText(stripped))
        assertTrue(TextVisit.styledPieces(stripped).none { FormattingCodes.BOLD in it.formatting })
    }

    @Test
    fun `wrap widths`() {
        assertEquals(320, ChatLayout.wrapWidth(320.0f, 1.0f, null))
        assertEquals(305, ChatLayout.wrapWidth(320.0f, 1.0f, ChatTag.MODIFIED))
        assertEquals(426, ChatLayout.wrapWidth(320.0f, 0.75f, null))
        assertEquals(411, ChatLayout.wrapWidth(320.0f, 0.75f, ChatTag.MODIFIED))
        assertEquals(427, HudSpec.chatMaxWidth(320, 0.75f))
        assertEquals(Int.MAX_VALUE, ChatLayout.wrapWidth(320.0f, 0.0f, null))
        assertEquals(40, HudSpec.chatWidth(0.0f))
        assertEquals(180, HudSpec.chatWidth(0.5f))
    }

    @Test
    fun `lines per page and line metrics`() {
        assertEquals(10, HudSpec.chatHeight(0.4375f) / HudSpec.chatLineHeight(0.0f))
        assertEquals(20, HudSpec.chatHeight(1.0f) / HudSpec.chatLineHeight(0.0f))
        assertEquals(13, HudSpec.chatLineHeight(0.5f))
        assertEquals(10, HudSpec.chatTextOffset(0.5f))
        assertEquals(18, HudSpec.chatLineHeight(1.0f))
        assertEquals(12, HudSpec.chatTextOffset(1.0f))
        assertEquals(10, HudSpec.chatHeight(1.0f) / HudSpec.chatLineHeight(1.0f))
        assertEquals(19, ChatLayout.pageStep(20))
    }

    @Test
    fun `lone surrogates measure as the replacement character`() {
        val measured = mutableListOf<Int>()
        ChatWrapper.wrap(TextComponent("\uD800a\uDC00"), 100) { codePoint, _ -> measured += codePoint; 6.0f }
        assertEquals(listOf(0xFFFD, 'a'.code, 0xFFFD), measured)
    }

    @Test
    fun `wrap at spaces and characters`() {
        val spaced = wrap("ab cd", 20)
        assertEquals(listOf("ab", " cd"), spaced.map { it.text })
        assertEquals(16, width(spaced[1]))
        assertTrue(spaced[1].indent)
        assertEquals(listOf("aaa", " a"), wrap("aaaa", 20).map { it.text })
        assertEquals(listOf("aaa", " b"), wrap("aaa b", 20).map { it.text })
        assertEquals(listOf("aaa"), wrap("aaa ", 20).map { it.text })
        assertEquals(listOf("a", " b"), wrap("ab", 1).map { it.text })
        assertEquals(listOf("a", " b"), wrap("ab", 0).map { it.text })
    }

    @Test
    fun `lines are reordered after the indent space`() {
        val lines = wrap("\u05d0\u05d1 \u05d2\u05d3", 20)
        assertEquals(listOf("\u05d0\u05d1", " \u05d2\u05d3"), lines.map { it.text })
        val reorder = { pieces: List<TextComponent> -> BidiUtil.visualPieces(pieces, true) }
        assertEquals(listOf("\u05d1\u05d0"), lines[0].display(reorder).map { it.message })
        assertEquals(listOf(" ", "\u05d3\u05d2"), lines[1].display(reorder).map { it.message })
        assertEquals(listOf("\u05d3\u05d2 "), BidiUtil.visualPieces(lines[1].pieces, true).map { it.message })
    }

    @Test
    fun `wrap at newlines`() {
        val lines = wrap("ab\ncd", 20)
        assertEquals(listOf("ab", "cd"), lines.map { it.text })
        assertFalse(lines[1].indent)
        val trailing = wrap("ab\n", 20)
        assertEquals(listOf("ab", ""), trailing.map { it.text })
        assertFalse(trailing[1].indent)
        assertEquals(listOf(""), wrap("", 20).map { it.text })
        assertEquals(listOf(""), ChatWrapper.wrap(BaseComponent(), 20, advance).map { it.text })
    }

    @Test
    fun `an object content wraps as one glyph and stays an object`() {
        val stone = ObjectComponent(ObjectComponent.AtlasSprite(ObjectComponent.BLOCKS, minecraft("block/stone")), "[block/stone]")
        val lines = ChatWrapper.wrap(BaseComponent(TextComponent("ab"), stone, TextComponent("cd e")), 30, advance)
        assertEquals(listOf("ab\uFFFCcd", " e"), lines.map { it.text })
        assertTrue(lines[0].pieces[1] === stone)
        assertEquals(listOf("ab", "\uFFFC", "cd"), lines[0].pieces.map { it.message })
    }

    @Test
    fun `styles carry across breaks and the indent is unstyled`() {
        val bold = TextComponent("aa bb").bold()
        val lines = ChatWrapper.wrap(BaseComponent(TextComponent("x"), bold), 20, advance)
        assertEquals(listOf("xaa", " bb"), lines.map { it.text })
        val indent = lines[1].pieces.first()
        assertEquals(" ", indent.message)
        assertTrue(indent.formatting.isEmpty())
        assertTrue(FormattingCodes.BOLD in lines[1].pieces[1].formatting)
        assertEquals(7.0f, advance.advance('a'.code, bold))
    }

    @Test
    fun `reset codes on a continued line return to the style at the break`() {
        fun colors(text: String, parent: TextComponent?) = ChatWrapper.wrap(LegacyComponentReader.parse(parent, text, links = false), 20, advance).map { line -> line.content.map { it.message to it.color } }
        assertEquals(listOf(listOf("aaa" to ChatColors.RED), listOf("bbb" to null)), colors("§raaa bbb", TextComponent("").color(ChatColors.RED)))
        assertEquals(listOf(listOf("aaa" to ChatColors.RED), listOf("bb" to ChatColors.RED, "c" to ChatColors.RED), listOf("cc" to null)), colors("§caaa bb§rc cc", null))
        assertEquals(listOf(listOf("a" to ChatColors.RED), listOf("b" to ChatColors.RED)), colors("a\n§rb", TextComponent("").color(ChatColors.RED)))
    }

    @Test
    fun `fade and alphas`() {
        val fade = ChatLayout.fade(190)
        assertEquals(0.25f, fade, 0.000001f)
        assertEquals(63, ChatLayout.alpha(fade, HudSpec.chatTextOpacity(1.0f)))
        assertEquals(31, ChatLayout.alpha(fade, 0.5f))
        val late = ChatLayout.fade(199)
        assertEquals(0.0025f, late, 0.000001f)
        assertTrue(late > ChatLayout.VISIBLE)
        assertEquals(0, ChatLayout.alpha(late, 0.5f))
        assertEquals(0, ChatLayout.alpha(late, 1.0f))
        assertEquals(0.1f, HudSpec.chatTextOpacity(0.0f), 0.000001f)
        assertEquals(25, ChatLayout.alpha(1.0f, HudSpec.chatTextOpacity(0.0f)))
        assertEquals(127, ChatLayout.queueAlpha(HudSpec.chatTextOpacity(1.0f)))
    }

    @Test
    fun `tooltips`() {
        assertEquals(200, ChatLayout.tooltipWidth(300))
        assertEquals(240, ChatLayout.tooltipWidth(480))
        assertEquals("hover", (ChatLayout.hoverTooltip(TextHoverEvent("hover"), false, null) as ChatComponent).message)
        val entity = EntityHoverEvent(UUID(0, 1), "minecraft:pig".toResourceLocation(), TextComponent("Pig"))
        assertNull(ChatLayout.hoverTooltip(entity, false, null))
        val lines = (ChatLayout.hoverTooltip(entity, true, null) as ChatComponent).message.lines()
        assertEquals(listOf("Pig", "00000000-0000-0000-0000-000000000001"), listOf(lines.first(), lines.last()))
        assertEquals(3, lines.size)
        val item = ItemHoverEvent(mapOf("id" to "minecraft:diamond_sword", "count" to 1))
        assertSame(item, ChatLayout.hoverTooltip(item, false, null))
    }

    @Test
    fun `clicks with and without shift`() {
        val click = CopyToClipboardClickEvent("x")
        val clickOnly = TextComponent("a").apply { clickEvent = click }
        assertEquals(ChatLayout.Click(null, null), ChatLayout.click(clickOnly, true))
        assertEquals(ChatLayout.Click(null, click), ChatLayout.click(clickOnly, false))
        val insertion = TextComponent("a").apply { clickEvent = click; this.insertion = "foo" }
        assertEquals(ChatLayout.Click("foo", null), ChatLayout.click(insertion, true))
        assertEquals(ChatLayout.LinkActions.CONFIRM, ChatLayout.link(true, true))
        assertEquals(ChatLayout.LinkActions.NOTHING, ChatLayout.link(false, true))
        assertEquals(ChatLayout.LinkActions.OPEN, ChatLayout.link(true, false))
    }

    @Test
    fun `command confirmations`() {
        assertNull(ChatLayout.commandConfirmation(CommandCheck.Results.NO_ISSUES))
        assertEquals(Pair("multiplayer.confirm_command.signature_required", "chat.copy"), ChatLayout.commandConfirmation(CommandCheck.Results.SIGNATURE_REQUIRED))
        assertEquals(Pair("multiplayer.confirm_command.parse_errors", "multiplayer.confirm_command.run_command"), ChatLayout.commandConfirmation(CommandCheck.Results.PARSE_ERRORS))
        assertEquals(Pair("multiplayer.confirm_command.permissions_required", "multiplayer.confirm_command.run_command"), ChatLayout.commandConfirmation(CommandCheck.Results.PERMISSIONS_REQUIRED))
    }

    @Test
    fun `run command confirmations offer to run in their english text`() {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        val lang = IntegratedAssets.DEFAULTS[minecraft("lang/en_us.json")].readJsonObject()
        for (result in listOf(CommandCheck.Results.PARSE_ERRORS, CommandCheck.Results.PERMISSIONS_REQUIRED)) {
            val message = lang[ChatLayout.commandConfirmation(result)!!.first].toString()
            assertFalse(message.contains("can't run"), message)
            assertTrue(message.contains("Run it anyway?"), message)
        }
    }

    private fun log() = ChatLog<String, String> { entry -> entry.message.split('\n') }.apply { perPage = 20 }

    @Test
    fun `chat log stores trust`() {
        val log = log()
        for (trust in ChatTrust.entries) {
            log.add("m", ChatLog.Source.PLAYER, null, 0, trust = trust)
            assertEquals(log.messages.first().trust, trust)
        }
        assertEquals(log.messages.map { it.trust }, ChatTrust.entries.reversed())
    }

    @Test
    fun `deletion waits 60 GUI ticks`() {
        val log = log()
        val signature = byteArrayOf(5)
        log.add("hello", ChatLog.Source.PLAYER, null, 100, signature)
        log.delete(signature.copyOf(), 130, "deleted")
        assertEquals("hello", log.messages.first().message)
        assertEquals(1, log.pendingDeletions)
        log.tick(159, "deleted")
        assertEquals("hello", log.messages.first().message)
        log.tick(160, "deleted")
        val marker = log.messages.first()
        assertEquals("deleted", marker.message)
        assertEquals(100L, marker.tick)
        assertNull(marker.signature)
        assertEquals(ChatTag.SYSTEM, marker.tag)
        assertEquals(ChatLog.Source.SERVER_SYSTEM, marker.source)
        assertEquals(0, log.pendingDeletions)
        log.delete(byteArrayOf(9), 500, "deleted")
        assertEquals(0, log.pendingDeletions)
    }

    @Test
    fun `scroll on arrival clamps at the top`() {
        val log = log()
        repeat(30) { log.add("m$it", ChatLog.Source.PLAYER, null, 0) }
        log.focused = true
        log.scroll(10, 20)
        log.add("new", ChatLog.Source.PLAYER, null, 0)
        assertEquals(10, log.scroll)
        assertTrue(log.newMessages)
        log.scroll(-10, 20)
        log.scroll(5, 20)
        log.add("next", ChatLog.Source.PLAYER, null, 0)
        assertEquals(6, log.scroll)
    }

    @Test
    fun `deletion refresh jumps to the bottom`() {
        val log = log()
        val signature = byteArrayOf(1)
        log.add("first", ChatLog.Source.PLAYER, null, 0, signature)
        repeat(29) { log.add("m$it", ChatLog.Source.PLAYER, null, 0) }
        log.focused = true
        log.scroll(5, 20)
        log.add("new", ChatLog.Source.PLAYER, null, 0)
        assertTrue(log.newMessages)
        log.delete(signature, 100, "deleted")
        assertEquals(0, log.scroll)
        assertFalse(log.newMessages)
        assertEquals("deleted", log.lines.last().content)
    }

    @Test
    fun `limits and refresh`() {
        val log = log()
        repeat(120) { log.add("a\nb", ChatLog.Source.PLAYER, null, 0) }
        assertEquals(100, log.messages.size)
        assertEquals(100, log.lines.size)
        assertTrue(log.lines.first().last)
        assertFalse(log.lines[1].last)
        log.focused = true
        log.scroll(5, 20)
        log.refresh(true)
        assertEquals(0, log.scroll)
    }

    @Test
    fun `reconfiguration snapshot`() {
        val history = ChatHistory(ChatHistory.Commands(null).apply { add("/cmd") })
        history.add("a")
        val log = log()
        log.add("message", ChatLog.Source.PLAYER, null, 100, byteArrayOf(1))
        log.delete(byteArrayOf(1), 110, "deleted")

        val snapshot = Pair(log.snapshot(), history.entries.toList())
        log.clear()
        history.reset()
        assertEquals(0, log.messages.size)
        assertEquals(listOf("/cmd"), history.entries)
        log.restore(snapshot.first)
        history.entries.clear()
        history.entries += snapshot.second
        assertEquals(listOf("message"), log.lines.map { it.content })
        assertEquals(1, log.pendingDeletions)
        assertEquals(listOf("/cmd", "a"), history.entries)

        log.clear()
        history.reset()
        assertEquals(0, log.lines.size)
        assertEquals(0, log.pendingDeletions)
        assertEquals(listOf("/cmd"), history.entries)
    }

    @Test
    fun `queue internal id`() {
        assertEquals("minecraft:internal/expand_chat_queue", ChatElement.EXPAND_QUEUE.toString())
    }

    @Test
    fun `flatten keeps non-empty pieces`() {
        val text: ChatComponent = BaseComponent(TextComponent("a"), BaseComponent(TextComponent("b"), TextComponent("")))
        assertEquals(listOf("a", "b"), ChatWrapper.flatten(text).map { it.message })
    }

    @Test
    fun `wrapping applies the piece limit before skipping empty pieces`() {
        val text = BaseComponent((List<ChatComponent>(TextVisit.MAX_PIECES) { EmptyPiece() } + TextComponent("tail")).toMutableList())
        assertEquals(listOf(""), ChatWrapper.wrap(text, 100, advance).map { it.text })
    }

    @Test
    fun `chat color stripping is ASCII case insensitive`() {
        assertEquals("§K§z", ChatText.stripColors("§K§K§c§z§R")); assertEquals("§Ka", LegacyComponentReader.strip("§Ka")); assertEquals("a", LegacyComponentReader.strip("§Ka"))
    }
}
