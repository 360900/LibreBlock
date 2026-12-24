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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.chat.message.ChatErrorMessage
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.chat.message.SignedChatMessage
import org.libreblock.data.chat.signature.MessageValidator
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.social.SocialManager
import org.libreblock.data.social.SocialSession
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.modding.event.events.chat.ChatConfigurationEvent
import org.libreblock.modding.event.events.chat.ChatDeleteEvent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.chat.ChatMessageS2CP
import org.libreblock.protocol.packets.s2c.play.chat.HideMessageS2CP
import org.libreblock.protocol.packets.s2c.play.chat.SignedChatMessageS2CP
import org.libreblock.protocol.packets.s2c.play.chat.UnsignedChatMessageS2CP
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.packets.s2c.play.bossbar.BossbarS2CF
import org.libreblock.protocol.packets.s2c.play.title.HotbarTextS2CP
import org.libreblock.protocol.packets.s2c.play.title.SubtitleS2CP
import org.libreblock.protocol.packets.s2c.play.title.TitleTextS2CP
import org.libreblock.protocol.packets.s2c.play.title.TitleTimesS2CP
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Message intake, delay queue and narration of spec ui/chat through the session's packet handlers. */
@Test(groups = ["protocol"])
class SessionChatTest {
    private val steve = UUID(0, 1)
    private val alex = UUID(0, 2)
    private val signature = repeat("05", 256)

    private class Setup(val session: PlaySession) {
        val shown = mutableListOf<ChatMessage>()
        val spoken = mutableListOf<String>()
        val deleted = mutableListOf<ByteArray>()
        val phases = mutableListOf<ChatConfigurationEvent.Phases>()
        var index = 0
    }

    private fun setup(mode: NarratorModes = NarratorModes.ALL, block: Setup.() -> Unit) {
        val session = PlayPacketTestUtil.session()
        val registries = session.registries
        registries.messageType.add(1, ChatMessageType(minecraft("say"), TypeProperties("chat.type.text", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap()), TypeProperties("chat.type.text.narrate", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap()), ChatTextPositions.CHAT))
        if (registries.messageType[DefaultMessageTypes.GAME] == null) registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
        session.language = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
                val format = mapOf("chat.type.text" to "<%s> %s", "chat.type.text.narrate" to "%s says %s", "chat.validation_error" to "Chat validation error")[key?.path] ?: return null
                return PlaceholderUtil.format(format, parent, restricted, *data)
            }
        }
        session.tabList.uuid[steve] = PlayerAdditional("Player")
        session.tabList.seen["Steve"] = steve
        session.tabList.uuid[alex] = PlayerAdditional("Alex")
        session.tabList.seen["Alex"] = alex
        val setup = Setup(session)
        session.events.listen<ChatMessageEvent> { setup.shown += it.message }
        session.events.listen<ChatDeleteEvent> { setup.deleted += it.signature }
        session.events.listen<ChatConfigurationEvent> { setup.phases += it.phase }
        session.chat.narrator.speaker = ChatNarrator.Speaker { text, _, _ -> setup.spoken += text }
        val chat = session.profiles.gui.chat
        val narrator = chat.narrator
        val delay = chat.delay
        chat.narrator = mode
        try {
            setup.block()
        } finally {
            chat.narrator = narrator
            chat.delay = delay
            chat.hideMatchedNames = true
        }
    }

    private fun uuid(uuid: UUID) = "%016x%016x".format(uuid.mostSignificantBits, uuid.leastSignificantBits).chunked(2).joinToString(" ")

    private fun Setup.player(sender: UUID, content: String, signed: Boolean = false): SignedChatMessageS2CP {
        val body = "${PlayPacketTestUtil.varInt(index++)} ${uuid(sender)} 00 ${if (signed) "01 $signature" else "00"} ${PlayPacketTestUtil.varInt(content.length)} ${content.toByteArray().joinToString(" ") { "%02x".format(it) }} ${repeat("00", 8)} ${repeat("00", 8)} 00 00 00 02 ${text("Steve")} 00"
        return read(session, body, ::SignedChatMessageS2CP).apply { handle(session) }
    }

    fun `player chat is decorated, tagged and narrated`() = setup {
        player(steve, "hi")
        val message = shown.single() as SignedChatMessage
        assertEquals(message.text.message, "<Steve> hi")
        assertEquals(message.trust, ChatTrust.NOT_SECURE)
        assertEquals(spoken, listOf("Steve says hi"))
    }

    /** ui/chat 4b, protocol/secure-chat 31 and ui/hud 64a: the local player's own chat is trusted, and so carries no tag, only on the integrated server. */
    fun `own chat is evaluated on a remote server and secure on the integrated one`() = setup {
        val own = session.player.uuid
        session.tabList.uuid[own] = PlayerAdditional("Player")
        player(own, "hi")
        assertEquals((shown.single() as SignedChatMessage).trust, ChatTrust.NOT_SECURE)
        SingleplayerSessions.attach(session, SingleplayerManager::class.java.allocate())
        player(own, "hi")
        assertEquals((shown.last() as SignedChatMessage).trust, ChatTrust.SECURE)
        player(steve, "hi")
        assertEquals((shown.last() as SignedChatMessage).trust, ChatTrust.NOT_SECURE)
    }

    fun `a player on the fetched block list is neither shown nor narrated`() = setup {
        val manager = SocialManager(Runnable::run)
        manager.fetch = { setOf(steve, session.player.uuid) }
        session::social.forceSet(SocialSession(manager, { true }))
        player(steve, "hi")
        assertEquals(shown.size, 1)
        manager.refresh(session.account)
        player(steve, "hi")
        assertEquals(shown.size, 1)
        assertEquals(spoken, listOf("Steve says hi"))
        player(alex, "hi")
        assertEquals(shown.size, 2)
        assertFalse(session.chat.blocked(session.player.uuid))
    }

    fun `unknown sender becomes a chat validation error`() = setup {
        player(UUID(0, 9), "hi")
        val message = shown.single() as ChatErrorMessage
        assertEquals(message.text.message, "<Steve> Chat validation error")
        assertEquals(spoken, listOf("Steve says Chat validation error"))
    }

    fun `narrator modes route chat and system messages`() {
        setup(NarratorModes.CHAT) {
            player(steve, "hi")
            read(session, "${text("server")} 00", ::ChatMessageS2CP).handle(session)
            read(session, "${text("overlay")} 01", ::ChatMessageS2CP).handle(session)
            assertEquals(spoken, listOf("Steve says hi", "server"))
        }
        setup(NarratorModes.SYSTEM) {
            player(steve, "hi")
            read(session, "${text("server")} 00", ::ChatMessageS2CP).handle(session)
            player(UUID(0, 9), "hi")
            read(session, "${text("overlay")} 01", ::ChatMessageS2CP).handle(session)
            assertEquals(spoken, listOf("server", "Steve says Chat validation error", "overlay"))
        }
    }

    fun `immediate overlay speech interrupts`() {
        setup(NarratorModes.SYSTEM) {
            val calls = mutableListOf<Pair<String, Boolean>>()
            session.chat.narrator.speaker = ChatNarrator.Speaker { text, interrupt, _ -> calls += text to interrupt }
            session.chat.overlay(TextComponent("Mount"), true, now = true)
            assertEquals(shown.single().text.message, "Mount")
            assertEquals(calls, listOf("Mount" to true))
        }
    }

    fun `disguised chat is shown at once with delay 0`() = setup {
        read(session, "${text("hello")} 02 ${text("Server")} 00", ::UnsignedChatMessageS2CP).handle(session)
        assertEquals(shown.single().text.message, "<Server> hello")
        assertEquals(spoken, listOf("Server says hello"))
    }

    fun `hide matched names drops blocked system senders`() = setup {
        session.chat.hidden += steve
        for (text in listOf("<Steve> hi", "Steve: hi", "<Alex> hi", "<§2Steve> hi", "<Herobrine> hi")) session.chat.system(ChatComponent.of(text))
        assertEquals(shown.map { it.text.message }, listOf("Steve: hi", "<Alex> hi", "<Herobrine> hi"))
        session.profiles.gui.chat.hideMatchedNames = false
        session.chat.system(ChatComponent.of("<Steve> hi"))
        assertEquals(shown.size, 4)
    }

    fun `blocked player chat is rejected`() = setup {
        session.chat.hidden += steve
        player(steve, "hi")
        assertTrue(shown.isEmpty())
        assertTrue(spoken.isEmpty())
    }

    fun `delayed messages and delete chat`() = setup {
        session.profiles.gui.chat.delay = 2.0
        session.tabList.uuid[steve]!!.validator = MessageValidator { message, _ -> message }
        player(steve, "first", signed = true)
        player(UUID(0, 9), "error", signed = true)
        assertEquals(session.chat.queue.size, 2)
        read(session, "00 $signature", ::HideMessageS2CP).handle(session)
        assertEquals(session.chat.queue.size, 1)
        assertTrue(deleted.isEmpty())
        read(session, "00 $signature", ::HideMessageS2CP).handle(session)
        assertEquals(session.chat.queue.size, 1)
        assertEquals(deleted.size, 1)
        session.chat.tick(false)
        assertTrue(shown.single() is ChatErrorMessage)
        assertEquals(session.chat.queue.size, 0)
    }

    fun `system chat is never delayed and reconfiguration flushes the queue`() = setup {
        session.profiles.gui.chat.delay = 6.0
        player(steve, "queued")
        session.chat.system(ChatComponent.of("system"))
        assertEquals(shown.map { it.text.message }, listOf("system"))
        session.chat.reconfigure()
        assertEquals(shown.map { it.text.message }, listOf("system", "<Steve> queued"))
        assertEquals(phases, listOf(ChatConfigurationEvent.Phases.START))
        assertEquals(session.chat.queue.size, 0)
    }

    fun `messages received before chat HUD attaches arrive in order`() = setup {
        read(session, "${text("Steve joined the game")} 00", ::ChatMessageS2CP).handle(session)
        read(session, "${text("overlay ignored")} 01", ::ChatMessageS2CP).handle(session)
        read(session, "${text("Welcome!")} 00", ::ChatMessageS2CP).handle(session)
        read(session, "${text("hello")} 02 ${text("Server")} 00", ::UnsignedChatMessageS2CP).handle(session)
        session.events.fire(ChatMessageEvent(session, InternalChatMessage(TextComponent("internal"))))

        val received = mutableListOf<String>()
        session.chat.attach({ received += it.text.message })

        read(session, "${text("after attach")} 00", ::ChatMessageS2CP).handle(session)
        assertEquals(received, listOf("Steve joined the game", "Welcome!", "<Server> hello", "[INTERNAL] internal", "after attach"))
    }

    fun `deletions and reset before chat HUD attaches are respected`() = setup {
        player(steve, "early", signed = true)
        read(session, "00 $signature", ::HideMessageS2CP).handle(session)
        val events = mutableListOf<String>()
        session.chat.attach(
            onMessage = { events += "msg:${it.text.message}" },
            onDelete = { events += "del:${it.size}" },
        )
        assertEquals(events, listOf("msg:<Steve> early", "del:256"))
    }

    fun `reset chat and disconnect clear pending pre-HUD messages`() = setup {
        session.chat.system(ChatComponent.of("before reset"))
        session.events.fire(ChatConfigurationEvent(session, ChatConfigurationEvent.Phases.RESET))
        session.chat.system(ChatComponent.of("after reset"))
        val received = mutableListOf<String>()
        session.chat.attach({ received += it.text.message })
        assertEquals(received, listOf("after reset"))

        session.chat.detach()
        session.chat.system(ChatComponent.of("before disconnect"))
        session.state = PlaySessionStates.DISCONNECTED
        received.clear()
        session.chat.attach({ received += it.text.message })
        assertTrue(received.isEmpty())
    }

    fun `concurrent messages during attach preserve order without loss or duplication`() = setup {
        val total = 150
        val mid = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val sender = thread {
            try {
                for (i in 0 until total) {
                    session.chat.system(ChatComponent.of("m$i"))
                    if (i == total / 2) mid.countDown()
                }
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
            }
        }
        assertTrue(mid.await(5, TimeUnit.SECONDS))
        val received = Collections.synchronizedList(mutableListOf<String>())
        session.chat.attach({ received += it.text.message })
        sender.join(5000)
        assertFalse(sender.isAlive)
        assertNull(failure.get())
        assertEquals(received, (0 until total).map { "m$it" })
    }

    /** The social interactions key outside a multiplayer server narrates queued and immediately. */
    fun `social interactions key without a multiplayer server narrates twice`() = setup {
        SingleplayerSessions.attach(session, SingleplayerManager::class.java.allocate())
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = session
        val immediate = mutableListOf<String>()
        val backend = object : NarratorBackend {
            override val active get() = true
            override fun say(text: String, interrupt: Boolean, volume: Float) {
                if (interrupt) immediate += text
            }

            override fun clear() = Unit
        }
        RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(renderer.context, Narrator(backend, { NarratorModes.ALL }))
        SocialInteractionsScreen.open(renderer, true)
        assertEquals(spoken.size, 1)
        assertEquals(immediate, spoken)
    }

    fun `own unsigned chat is hidden with only secure chat on a remote server and shown by a lan host`() = setup {
        val own = session.player.uuid
        session.tabList.uuid[own] = PlayerAdditional("Player")
        val chat = session.profiles.gui.chat
        chat.onlyShowSecureChat = true
        try {
            player(own, "hi")
            assertTrue(shown.isEmpty())
            assertTrue(spoken.isEmpty())
            SingleplayerSessions.attach(session, SingleplayerManager::class.java.allocate().apply { this::published.forceSet(true) })
            player(own, "hi")
            assertEquals((shown.single() as SignedChatMessage).trust, ChatTrust.SECURE)
        } finally {
            chat.onlyShowSecureChat = false
        }
    }

    fun `overlay system chat is spoken on every arrival`() {
        for ((mode, count) in listOf(NarratorModes.OFF to 0, NarratorModes.ALL to 2, NarratorModes.CHAT to 0, NarratorModes.SYSTEM to 2)) setup(mode) {
            val interrupts = mutableListOf<Boolean>()
            session.chat.narrator.speaker = ChatNarrator.Speaker { text, interrupt, _ -> spoken += text; interrupts += interrupt }
            repeat(2) { read(session, "${text("overlay")} 01", ::ChatMessageS2CP).handle(session) }
            assertEquals(spoken, List(count) { "overlay" }, "$mode")
            assertEquals(interrupts, List(count) { false })
        }
    }

    fun `titles boss bars and the action bar packet are never spoken`() {
        for (mode in NarratorModes.entries) setup(mode) {
            val bar = repeat("07", 16)
            read(session, text("Title"), ::TitleTextS2CP).handle(session)
            read(session, text("Subtitle"), ::SubtitleS2CP).handle(session)
            read(session, "00 00 00 0A 00 00 00 46 00 00 00 14", ::TitleTimesS2CP).handle(session)
            read(session, "$bar 00 ${text("Boss")} 3F 80 00 00 00 00 00", BossbarS2CF::create).handle(session)
            read(session, "$bar 03 ${text("Other")}", BossbarS2CF::create).handle(session)
            read(session, "$bar 02 3F 00 00 00", BossbarS2CF::create).handle(session)
            read(session, "$bar 01", BossbarS2CF::create).handle(session)
            read(session, text("Bar"), ::HotbarTextS2CP).handle(session)
            assertEquals(shown.map { it.text.message }, listOf("Bar"))
            assertTrue(spoken.isEmpty(), "$mode")
        }
    }
}
