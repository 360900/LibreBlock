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

package org.libreblock.data.chat

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.chat.ChatNarrator.Kind
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.util.KUtil.toResourceLocation
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of spec ui/chat for message intake, the delay queue, history and narration. */
class ChatSpecTest {
    private val now = Instant.parse("2026-01-01T00:10:00Z")

    private fun trust(text: String, unsigned: ChatComponent?, displayed: ChatComponent = unsigned ?: TextComponent(text), timestamp: Instant = now, signed: Boolean = true): ChatTrust {
        val decorated = BaseComponent(TextComponent("<Steve> "), displayed)
        return ChatTrust.evaluate(false, signed, now, timestamp, decorated, text, unsigned)
    }

    @Test
    fun `trust of signed messages`() {
        assertEquals(ChatTrust.SECURE, trust("hello", null))
        assertEquals(ChatTrust.NOT_SECURE, trust("hello", null, timestamp = now.minusSeconds(8 * 60)))
        assertEquals(ChatTrust.SECURE, trust("hello", null, timestamp = now.minusSeconds(7 * 60)))
        assertEquals(ChatTrust.NOT_SECURE, trust("hello", null, signed = false))
        assertEquals(ChatTrust.SECURE, ChatTrust.evaluate(true, false, now, now, TextComponent("x"), "hello", null))
    }

    @Test
    fun `modified trust`() {
        assertEquals(ChatTrust.MODIFIED, trust("hello", TextComponent("HELLO")))
        assertEquals(ChatTrust.MODIFIED, trust("hello", ChatComponent.of("he§cllo")))
        assertEquals("he§cllo", ChatText.raw(ChatComponent.of("he§cllo")))
        val font = TextComponent("hello").apply { font = "minecraft:alt".toResourceLocation() }
        assertEquals(ChatTrust.MODIFIED, trust("hello", font, displayed = TextComponent("hello")))
        assertEquals(ChatTrust.SECURE, trust("hello", TextComponent("hello").apply { this.font = "minecraft:default".toResourceLocation() }))
    }

    @Test
    fun `partially filtered content`() {
        val mask = BitSet().apply { set(2); set(3) }
        val content = ChatText.filtered("hello", mask, TextComponent("chat.filtered")) as BaseComponent
        assertEquals(listOf("he", "##", "o"), content.parts.map { it.message })
        val filtered = content.parts[1] as TextComponent
        assertEquals(ChatColors.DARK_GRAY, filtered.color)
        assertEquals("chat.filtered", (filtered.hoverEvent as TextHoverEvent).text.message)
        val outside = runCatching { ChatText.filtered("hi", BitSet().apply { set(2) }, TextComponent("")) }
        assertTrue(outside.exceptionOrNull() is IndexOutOfBoundsException)
    }

    @Test
    fun `system sender guess`() {
        assertEquals("b", ChatText.guessName("a<b>c<d>"))
        assertEquals("Steve", ChatText.guessName(ChatText.deformat(ChatText.raw(ChatComponent.of("<§2Steve> hi")))))
        assertEquals("Steve", ChatText.guessName(ChatText.deformat("<§2Steve> hi")))
        assertNull(ChatText.guessName("Steve: hi"))
        assertEquals("ab�", ChatText.deformat("a§xb\uD800§"))
    }

    @Test
    fun `blocked and friend only`() {
        val local = UUID(1, 1)
        val steve = UUID(2, 2)
        assertTrue(SessionChat.blocked(steve, local, setOf(steve)))
        assertFalse(SessionChat.blocked(SessionChat.NIL, local, setOf(SessionChat.NIL)))
        assertFalse(SessionChat.blocked(local, local, setOf(local)))
        assertFalse(SessionChat.friendOnly(steve, local, false, null))
        assertTrue(SessionChat.friendOnly(steve, local, true, null))
        assertFalse(SessionChat.friendOnly(local, local, true, null))
        assertFalse(SessionChat.friendOnly(steve, local, true, setOf(steve)))
    }

    @Test
    fun `chat colors off strips color and format codes`() {
        val text = ChatComponent.of("§cred §zx") as TextComponent
        assertEquals("§cred §zx", ChatText.raw(text))
        assertEquals(ChatColors.RED, text.color)
        assertEquals("red x", text.message)
        val plain = ChatText.withoutColors(BaseComponent(TextComponent("<Steve> "), text)) as BaseComponent
        assertEquals("<Steve> red §zx", ChatText.raw(plain))
        assertEquals("<Steve> red x", plain.message)
        assertNull((plain.parts.last() as TextComponent).color)
        assertEquals("red §zx", ChatText.stripColors("§cred §zx"))
        assertEquals("ab", ChatText.stripColors("§La§Rb"))
    }

    @Test
    fun `submit normalization`() {
        assertEquals("hi there", ChatText.normalize("  hi   there  "))
        assertEquals("/say hi", ChatText.normalize(" /say hi"))
        assertEquals(256, ChatText.normalize("a".repeat(300)).length)
        assertEquals("", ChatText.normalize("   "))
    }

    @Test
    fun `decoration arguments and style`() {
        val translator = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
                val format = mapOf("chat.type.text.narrate" to "%s says %s", "commands.message.display.incoming" to "%s whispers to you: %s", "chat.type.team.sent" to "-> %s <%s> %s")[key?.path] ?: return null
                return PlaceholderUtil.format(format, parent, restricted, *data)
            }
        }
        val parameters = mapOf(ChatParameter.SENDER to TextComponent("Steve"), ChatParameter.CONTENT to TextComponent("hi"))
        val narration = TypeProperties("chat.type.text.narrate", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap())
        assertEquals("Steve says hi", narration.decorate(translator, parameters).message)
        val team = TypeProperties("chat.type.team.sent", listOf(ChatParameter.TARGET, ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap())
        assertEquals("->  <Steve> hi", team.decorate(translator, parameters).message)
        val incoming = TypeProperties("commands.message.display.incoming", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), mapOf("color" to "gray", "italic" to true))
        val decorated = incoming.decorate(translator, parameters)
        assertEquals("Steve whispers to you: hi", decorated.message)
        for (part in (decorated as BaseComponent).parts) {
            part as TextComponent
            assertEquals(ChatColors.GRAY, part.color)
            assertTrue(FormattingCodes.ITALIC in part.formatting)
        }
    }

    @Test
    fun `delay milliseconds and option label`() {
        assertEquals(300L, ChatDelayQueue.millis(0.3))
        assertEquals(6000L, ChatDelayQueue.millis(6.0))
        assertEquals(Pair("options.chat.delay", "0.3"), ChatDelayQueue.label(0.3))
        assertEquals(Pair("options.chat.delay_none", null), ChatDelayQueue.label(0.0))
    }

    private class Clock(var time: Long) {
        fun queue() = ChatDelayQueue { time }
    }

    @Test
    fun `delay queue releases one message per delay`() {
        val clock = Clock(10_000)
        val queue = clock.queue()
        val shown = mutableListOf<Pair<String, Long>>()
        for (name in listOf("A", "B", "C")) queue.add(500, null) { shown += Pair(name, clock.time); true }
        val start = clock.time
        while (clock.time < start + 2000) {
            queue.tick(500, false)
            clock.time += 50
        }
        assertEquals(listOf(Pair("A", start), Pair("B", start + 500), Pair("C", start + 1000)), shown)
    }

    @Test
    fun `paused ticks credit the release time`() {
        val clock = Clock(10_000)
        val queue = clock.queue()
        val shown = mutableListOf<Long>()
        queue.add(500, null) { shown += clock.time; true }
        queue.add(500, null) { shown += clock.time; true }
        queue.tick(500, false)
        val released = clock.time
        assertEquals(released, queue.released)
        repeat(10) { clock.time += 50; queue.tick(500, true) }
        assertEquals(released + 500, queue.released)
        clock.time = released + 950
        queue.tick(500, false)
        assertEquals(1, shown.size)
        clock.time = released + 1000
        queue.tick(500, false)
        assertEquals(listOf(released, released + 1000), shown)
    }

    @Test
    fun `rejected entries are consumed in the same tick`() {
        val clock = Clock(10_000)
        val queue = clock.queue()
        val released = mutableListOf<String>()
        queue.add(2000, null) { released += "X"; false }
        queue.add(2000, null) { released += "Y"; true }
        queue.tick(2000, false)
        assertEquals(listOf("X", "Y"), released)
        assertEquals(0, queue.size)
    }

    @Test
    fun `queue indicator click releases only the head`() {
        val queue = Clock(0).queue()
        val released = mutableListOf<String>()
        queue.add(2000, null) { released += "A"; true }
        queue.add(2000, null) { released += "B"; true }
        assertEquals(2, queue.size)
        queue.expand()
        assertEquals(listOf("A"), released)
        assertEquals(1, queue.size)
    }

    @Test
    fun `delete chat removes queued messages by queue signature`() {
        val queue = Clock(0).queue()
        val signature = byteArrayOf(1, 2, 3)
        queue.add(2000, null) { true }
        assertFalse(queue.remove(signature))
        assertEquals(1, queue.size)
        queue.add(2000, signature.copyOf()) { true }
        assertTrue(queue.remove(signature))
        assertEquals(1, queue.size)
    }

    @Test
    fun `delay 0 flushes and releases at once`() {
        val queue = Clock(0).queue()
        val released = mutableListOf<String>()
        queue.add(0, null) { released += "now"; true }
        queue.add(1000, null) { released += "queued"; true }
        queue.tick(0, true)
        assertEquals(listOf("now"), released)
        queue.tick(0, false)
        assertEquals(listOf("now", "queued"), released)
        assertEquals(0L, queue.released)
    }

    @Test
    fun `history navigation`() {
        val history = ChatHistory(ChatHistory.Commands(null))
        history.add("a")
        history.add("b")
        history.layout()
        var input = "x"
        val seen = mutableListOf<String>()
        for (delta in listOf(-1, -1, -1, 1, 1)) {
            history.move(delta, input)?.let { input = it }
            seen += input
        }
        assertEquals(listOf("b", "a", "a", "b", "x"), seen)
    }

    @Test
    fun `history limits and persistent commands`() {
        val file = Files.createTempFile("command_history", ".txt")
        Files.write(file, (0 until 120).map { "/c$it" })
        val commands = ChatHistory.Commands(file)
        assertEquals(120, commands.entries.size)
        val history = ChatHistory(commands)
        assertEquals(120, history.entries.size)
        history.add("hi there")
        history.add("hi there")
        assertEquals(120, history.entries.size)
        assertEquals("hi there", history.entries.last())
        history.add("/cmd")
        assertEquals("/cmd", Files.readAllLines(file).last())
        assertEquals(120, Files.readAllLines(file).size)
        history.entries.clear()
        history.add("a")
        history.reset()
        assertEquals(commands.entries, history.entries)
        Files.delete(file)
    }

    @Test
    fun `drafts on close`() {
        assertNull(ChatHistory.draft("hi", "hi", false, true, false, true))
        assertEquals("hi", ChatHistory.draft("hi", "hi", false, true, true, true))
        assertEquals("old", ChatHistory.draft("old", "hi", false, false, false, true))
        assertEquals("typed", ChatHistory.draft(null, "typed", false, false, false, false))
        assertNull(ChatHistory.draft("hi", "typed", true, false, true, false))
        assertNull(ChatHistory.draft("hi", "  ", false, false, true, false))
    }

    @Test
    fun `narrator modes`() {
        assertEquals(NarratorModes.ALL, NarratorModes.byId(5))
        assertEquals(NarratorModes.SYSTEM, NarratorModes.byId(-1))
        val spoken = mutableListOf<Triple<String, Boolean, Float>>()
        var mode = NarratorModes.CHAT
        val narrator = ChatNarrator({ mode }, { 0.5f }) { text, interrupt, volume -> spoken += Triple(text, interrupt, volume) }
        narrator.narrate(Kind.CHAT, "player")
        narrator.narrate(Kind.SYSTEM_OR_CHAT, "system")
        narrator.narrate(Kind.SYSTEM, "overlay")
        assertEquals(listOf("player", "system"), spoken.map { it.first })
        spoken.clear()
        mode = NarratorModes.SYSTEM
        narrator.narrate(Kind.CHAT, "player")
        narrator.narrate(Kind.SYSTEM_OR_CHAT, "system")
        narrator.narrate(Kind.SYSTEM_OR_CHAT, "error")
        narrator.narrate(Kind.SYSTEM_OR_CHAT, "")
        narrator.narrateNow("muted")
        assertEquals(listOf(Triple("system", false, 0.5f), Triple("error", false, 0.5f), Triple("muted", true, 0.5f)), spoken)
        spoken.clear()
        mode = NarratorModes.OFF
        narrator.narrate(Kind.SYSTEM_OR_CHAT, "system")
        assertTrue(spoken.isEmpty())
    }

    @Test
    fun `decoration style carries shadow click and hover to arguments`() {
        val translator = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
                return PlaceholderUtil.format("%s %s", parent, restricted, *data)
            }
        }
        val style = mapOf(
            "shadow_color" to 0xFF00FF00.toInt(),
            "click_event" to mapOf("action" to "open_url", "url" to "https://example.com"),
            "hover_event" to mapOf("action" to "show_text", "value" to "Tip"),
        )
        val properties = TypeProperties("chat.type.text", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), style)
        val decorated = properties.decorate(translator, mapOf(ChatParameter.SENDER to TextComponent("Steve"), ChatParameter.CONTENT to TextComponent("hi"))) as BaseComponent
        val parts = decorated.parts.filterIsInstance<TextComponent>()
        assertTrue(parts.isNotEmpty())
        for (part in parts) {
            assertEquals(0xFF00FF00.toInt(), part.shadowColor)
            assertTrue(part.clickEvent is OpenURLClickEvent)
            assertEquals("Tip", (part.hoverEvent as TextHoverEvent).text.message)
        }
    }

    @Test
    fun `the command history survives damage, a kill and a second client`(@TempDir directory: Path) {
        val file = directory.resolve("command_history.txt")
        val damaged = "/a\n".toByteArray() + 0xFF.toByte()
        Files.write(file, damaged)
        ChatHistory.Commands(file).add("/b")
        assertEquals(damaged.toList(), Files.readAllBytes(directory.resolve("command_history.txt.corrupt")).toList())

        val earlier = Files.createLink(directory.resolve("earlier"), file) // sees every write into the old file
        val first = ChatHistory.Commands(file)
        val second = ChatHistory.Commands(file)
        first.add("/c")
        assertEquals(listOf("/b"), Files.readAllLines(earlier))
        second.add("/d")
        assertEquals(listOf("/b", "/c", "/d"), Files.readAllLines(file))
    }

    @Test
    fun `zeros in the command history are kept apart and never offered`(@TempDir directory: Path) {
        val file = directory.resolve("command_history.txt")
        val damaged = "/a\n/b\n".toByteArray() + ByteArray(64)
        Files.write(file, damaged)
        val commands = ChatHistory.Commands(file)
        assertEquals(listOf("/a", "/b"), commands.entries)
        commands.add("/c")
        assertEquals(listOf("/a", "/b", "/c"), Files.readAllLines(file))
        assertEquals(damaged.toList(), Files.readAllBytes(directory.resolve("command_history.txt.corrupt")).toList())
    }
}
