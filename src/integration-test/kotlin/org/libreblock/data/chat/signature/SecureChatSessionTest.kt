/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.chat.signature

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.client.ClientOptions
import org.libreblock.client.server.ServerData
import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.nodes.SessionNode
import org.libreblock.commands.parser.brigadier.string.StringParser
import org.libreblock.commands.parser.minecraft.message.MessageParser
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.config.profile.delegate.AbstractProfileDelegate
import org.libreblock.data.accounts.Account
import org.libreblock.data.chat.ChatTrust
import org.libreblock.data.chat.message.ChatErrorMessage
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.chat.message.SignedChatMessage
import org.libreblock.data.chat.signature.signer.MessageSigner3
import org.libreblock.data.chat.signature.signer.MessageSigningUtil
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.PlayerPrivateKey
import org.libreblock.data.entities.entities.player.local.ProfileKeyManager
import org.libreblock.data.entities.entities.player.local.SignatureKeyManagement
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostOptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostedWorld
import org.libreblock.modding.event.events.SystemToastEvent
import org.libreblock.modding.event.events.chat.ChatDeleteEvent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.SessionDataC2SP
import org.libreblock.protocol.packets.c2s.play.chat.ChatCommandSignedC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.chat.MessageAcknowledgementC2SP
import org.libreblock.protocol.packets.c2s.play.chat.SignedChatMessageC2SP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.chat.HideMessageS2CP
import org.libreblock.protocol.packets.s2c.play.chat.SignedChatMessageS2CP
import org.libreblock.protocol.protocol.buffers.play.readChatType
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.time.Instant
import java.util.*
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Session test vectors of spec protocol/secure-chat. */
@Test(groups = ["signature"])
class SecureChatSessionTest {
    private val keys: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val steve = UUID(0L, 0x51L)
    private val now = Instant.ofEpochMilli(1_000_000_000L)

    private fun session(): Pair<PlaySession, MutableList<ChatMessage>> {
        val session = PlayPacketTestUtil.session()
        session.language = TRANSLATOR
        session.secureChat.clock = { now }
        session.server = ServerData("Signing", "signing.test").apply { signChat = true }
        session::util.forceSet(SessionUtil(session))
        val messages = mutableListOf<ChatMessage>()
        session.events.listen<ChatMessageEvent> { messages += it.message }
        return Pair(session, messages)
    }

    private fun PlaySession.steve(validator: MessageValidator? = null, chatSession: RemoteChatSession? = null): PlayerAdditional {
        val entry = PlayerAdditional("Steve")
        tabList.uuid[steve] = entry
        secureChat.reset(entry)
        chatSession?.let { entry.chatSession = it }
        validator?.let { entry.validator = it }
        return entry
    }

    private fun pair() = PlayerPrivateKey(keys.private, PlayerPublicKey(now.plusSeconds(86400L), keys.public, byteArrayOf(1)), now.plusSeconds(3600L))

    private fun str(value: String): String {
        val bytes = value.toByteArray()
        return varInt(bytes.size) + " " + bytes.joinToString(" ") { "%02x".format(it) }
    }

    private fun uuid(uuid: UUID) = "%016x%016x".format(uuid.mostSignificantBits, uuid.leastSignificantBits).chunked(2).joinToString(" ")
    private fun long(value: Long) = "%016x".format(value).chunked(2).joinToString(" ")
    private fun sig(signature: MessageSignature) = signature.bytes.joinToString(" ") { "%02x".format(it) }

    private val chatType = "00 ${str("chat.type.text")} 02 00 02 00 ${str("chat.type.text.narrate")} 02 00 02 00"

    private fun PlaySession.chatPacket(global: Int, index: Int = 0, signature: MessageSignature? = null, content: String = "hi", millis: Long = now.toEpochMilli(), salt: Long = 0L, lastSeen: List<String> = emptyList(), unsigned: String? = null, filter: String = "00"): SignedChatMessageS2CP {
        val hex = listOf(
            varInt(global), uuid(steve), varInt(index), signature?.let { "01 ${sig(it)}" } ?: "00",
            str(content), long(millis), long(salt), varInt(lastSeen.size), *lastSeen.toTypedArray(),
            unsigned?.let { "01 $it" } ?: "00", filter, chatType, text("Steve"), "00",
        ).joinToString(" ")
        return read(this, hex, ::SignedChatMessageS2CP)
    }

    private fun font(text: String, font: String) = "0A 08 00 04 74 65 78 74 ${str(text).let { "00 $it" }} 08 00 04 66 6F 6E 74 00 ${str(font)} 00"

    private fun signed(session: UUID, index: Int, content: String, millis: Long = now.toEpochMilli(), salt: Long = 0L) = MessageSigner3(session, index).sign(keys.private, steve, MessageBody(content, Instant.ofEpochMilli(millis), salt, LastSeenMessageList.EMPTY))!!

    private fun PlaySession.commands(): SessionNode {
        val root = SessionNode()
        root.addChild(LiteralNode("say").addChild(ArgumentNode("message", MessageParser, executable = true)))
        root.addChild(LiteralNode("msg").addChild(ArgumentNode("targets", StringParser(StringParser.StringModes.SINGLE)).addChild(ArgumentNode("message", MessageParser, executable = true))))
        root.addChild(LiteralNode("execute").addChild(LiteralNode("run", redirect = root)))
        root.addChild(LiteralNode("gamemode").addChild(ArgumentNode("gamemode", StringParser(StringParser.StringModes.SINGLE), executable = true)))
        commands = root
        return root
    }

    private fun PlaySession.type(text: String) = ChatNode.CHAT.execute(CommandReader(text), CommandStack(this))

    private fun verify(packet: ChatCommandSignedC2SP, session: PlaySession, local: LocalChatSession, name: String, value: String, index: Int, entry: Int = 0) {
        assertEquals(packet.signature[entry].first, name)
        val signature = MessageSignature(packet.signature[entry].second)
        assertTrue(MessageSigningUtil.verify(keys.public, signature, MessageLink(index, session.player.uuid, local.sessionId), MessageBody(value, packet.time, packet.salt, packet.acknowledgement.lastSeen)))
    }

    fun `signed say command`() {
        val (session, _) = session()
        session.commands()
        val local = LocalChatSession(UUID.randomUUID(), pair(), 4)
        session.secureChat.local = local
        session.type("/say a b")
        val packet = session.assertPacket(ChatCommandSignedC2SP::class.java)
        assertEquals(packet.command, "say a b")
        assertEquals(packet.signature.map { it.first }, listOf("message"))
        verify(packet, session, local, "message", "a b", 4)
        val next = local.sign(session.player.uuid, MessageBody("x", now, 0L, LastSeenMessageList.EMPTY))!!
        assertTrue(MessageSigningUtil.verify(keys.public, next, MessageLink(5, session.player.uuid, local.sessionId), MessageBody("x", now, 0L, LastSeenMessageList.EMPTY)))
    }

    fun `signed msg command`() {
        val (session, _) = session()
        session.commands()
        val local = LocalChatSession(UUID.randomUUID(), pair())
        session.secureChat.local = local
        session.type("/msg Steve hi")
        val packet = session.assertPacket(ChatCommandSignedC2SP::class.java)
        assertEquals(packet.signature.map { it.first }, listOf("message"))
        verify(packet, session, local, "message", "hi", 0)
    }

    fun `redirect to root is not signed`() {
        val (session, _) = session()
        session.commands()
        session.secureChat.local = LocalChatSession(UUID.randomUUID(), pair())
        session.secureChat.tracker.track(MessageSignature(ByteArray(256)), true)
        session.type("/execute run say hi")
        assertEquals(session.assertPacket(CommandC2SP::class.java).command, "execute run say hi")
        assertEquals(session.secureChat.tracker.offset, 1)
        session.type("/gamemode creative")
        assertEquals(session.assertPacket(CommandC2SP::class.java).command, "gamemode creative")
        assertEquals(session.secureChat.tracker.offset, 1)
    }

    fun `repeated argument names each get an entry and an index`() {
        val (session, _) = session()
        val local = LocalChatSession(UUID.randomUUID(), pair())
        session.secureChat.local = local
        session.secureChat.sendCommand("x a b", listOf("message" to "a", "message" to "b"))
        val packet = session.assertPacket(ChatCommandSignedC2SP::class.java)
        assertEquals(packet.signature.map { it.first }, listOf("message", "message"))
        verify(packet, session, local, "message", "a", 0)
        verify(packet, session, local, "message", "b", 1, entry = 1)
    }

    fun `signed command without session`() {
        val (session, _) = session()
        session.commands()
        session.secureChat.tracker.track(MessageSignature(ByteArray(256)), true)
        session.type("/say a")
        val packet = session.assertPacket(ChatCommandSignedC2SP::class.java)
        assertTrue(packet.signature.isEmpty())
        assertEquals(packet.acknowledgement.offset, 1)
        assertEquals(session.secureChat.tracker.offset, 0)
    }

    fun `too many signed arguments disconnect`() {
        val (session, _) = session()
        session::error.forceSet(DataObserver(null))
        session.secureChat.local = LocalChatSession(UUID.randomUUID(), pair())
        session.secureChat.sendCommand("x", List(9) { "a$it" to "v" })
        session.assertNoPacket()
        assertEquals((session.error as ChatDisconnectException).reason, "disconnect.genericReason")
    }

    private fun response(pair: PlayerPrivateKey) = mapOf<String, Any>(
        "keyPair" to mapOf("privateKey" to Base64.getEncoder().encodeToString(pair.private.encoded), "publicKey" to Base64.getEncoder().encodeToString(pair.playerKey.publicKey.encoded)),
        "publicKeySignatureV2" to Base64.getEncoder().encodeToString(pair.playerKey.signature),
        "expiresAt" to pair.playerKey.expiresAt.toString(),
        "refreshedAfter" to pair.refreshAfter.toString(),
    )

    fun `key preparation keeps the session`() {
        val (session, _) = session()
        var clock = now
        var fetch: () -> Map<String, Any>? = { response(pair()) }
        val manager = ProfileKeyManager({ fetch() }, null, { clock }, Runnable::run)
        val keys = session.player.keyManagement
        keys.manager = manager
        keys.startPending()
        session.secureChat.tick()
        session.assertPacket(SessionDataC2SP::class.java)
        val local = session.secureChat.local!!

        clock = now.plusSeconds(7200L)
        fetch = { throw IllegalStateException("missing key") }
        keys.startPending()
        session.secureChat.tick()
        session.assertNoPacket()
        assertEquals(manager.pair, local.pair)

        fetch = { null }
        keys.startPending()
        session.secureChat.tick()
        session.assertNoPacket()
        assertNull(manager.pair)
        assertNull(keys.pair)
        assertTrue(session.secureChat.local === local)
    }

    fun `publishing to LAN prepares a key pair`() {
        val (session, _) = session()
        session.player.keyManagement.manager = ProfileKeyManager({ response(pair()) }, null, { now }, Runnable::run)
        assertNull(HostedWorld.publish(session, HostOptionsSpec.Scope(true, null)))
        assertNull(HostedWorld.publish(session, HostOptionsSpec.Scope(false, null)))
        session.secureChat.tick()
        session.assertNoPacket()
        HostedWorld.publish(session, HostOptionsSpec.Scope(false, 25565))
        session.secureChat.tick()
        session.assertPacket(SessionDataC2SP::class.java)
    }

    fun `republishing on a new port prepares a key pair`() {
        val (session, _) = session()
        session.player.keyManagement.manager = ProfileKeyManager({ response(pair()) }, null, { now }, Runnable::run)
        HostedWorld.publish(session, HostOptionsSpec.Scope(true, 25565))
        session.secureChat.tick()
        session.assertPacket(SessionDataC2SP::class.java)
    }

    fun `offline developer mode never obtains a key pair`() {
        val (session, _) = session()
        ClientOptions.offlineDeveloperMode = true
        try {
            assertNull(SignatureKeyManagement(session, session.account).manager)
        } finally {
            ClientOptions.offlineDeveloperMode = false
        }
    }

    fun `unprompted command is not signed`() {
        val (session, _) = session()
        session.commands()
        session.secureChat.local = LocalChatSession(UUID.randomUUID(), pair())
        assertFalse(session.util.runCommand("say hi"))
        session.assertNoPacket()
        assertTrue(session.util.runCommand("gamemode creative"))
        assertEquals(session.assertPacket(CommandC2SP::class.java).command, "gamemode creative")
    }

    fun `chat message`() {
        val (session, _) = session()
        val local = LocalChatSession(UUID.randomUUID(), pair())
        session.secureChat.local = local
        session.util.sendChatMessage("hello")
        val packet = session.assertPacket(SignedChatMessageC2SP::class.java)
        assertEquals(packet.message.decodeToString(), "hello")
        assertTrue(MessageSigningUtil.verify(keys.public, MessageSignature(packet.signature!!), MessageLink(0, session.player.uuid, local.sessionId), MessageBody("hello", packet.time, packet.salt, LastSeenMessageList.EMPTY)))
        assertEquals(packet.acknowledgement.checksum, 1)

        session.secureChat.local = null
        session.util.sendChatMessage("hello")
        assertNull(session.assertPacket(SignedChatMessageC2SP::class.java).signature)
    }

    fun `chat session update`() {
        val (session, _) = session()
        val pair = pair()
        session.secureChat.use(pair)
        val update = session.assertPacket(SessionDataC2SP::class.java)
        assertEquals(update.publicKey, pair.playerKey)
        assertEquals(update.sessionId.version(), 4)
        session.secureChat.use(pair)
        session.assertNoPacket()
        session.secureChat.use(pair.copy(refreshAfter = now))
        assertTrue(session.assertPacket(SessionDataC2SP::class.java).sessionId != update.sessionId)
    }

    fun `publishing restarts social state and key preparation before listening`() {
        val (session, _) = session()
        session.player.keyManagement.manager = ProfileKeyManager({ response(pair()) }, null, { now }, Runnable::run)
        session.social.seen[steve] = "Steve"
        session.social.signedMessage(steve, "Steve")
        HostedWorld.publish(session, HostOptionsSpec.Scope(false, 25565))
        assertTrue(session.social.seen.isEmpty())
        assertTrue(session.social.messageSenders().isEmpty())
        session.secureChat.tick()
        session.assertPacket(SessionDataC2SP::class.java)
    }

    fun `publishing refreshes the account block list when signing`() {
        val (session, _) = session()
        session.player.keyManagement.manager = ProfileKeyManager({ response(pair()) }, null, { now }, Runnable::run)
        val asked = LinkedBlockingQueue<Account>()
        session.social.manager.fetch = { asked += it; emptySet() }
        HostedWorld.publish(session, HostOptionsSpec.Scope(true, 25565))
        HostedWorld.publish(session, HostOptionsSpec.Scope(false, 25565))
        assertEquals(asked.poll(5, TimeUnit.SECONDS), session.account)
        assertNull(asked.poll())
    }

    fun `published offline login starts no extra key preparation`() {
        val (session, _) = session()
        var fetches = 0
        session.player.keyManagement.manager = ProfileKeyManager({ fetches++; response(pair()) }, null, { now }, Runnable::run)
        val manager = SingleplayerManager::class.java.allocate()
        manager::published.forceSet(true)
        SingleplayerSessions.attach(session, manager)
        session.secureChat.login(false, false)
        assertEquals(fetches, 0)
        session.secureChat.tick()
        session.assertNoPacket()

        val (online, _) = session()
        online.player.keyManagement.manager = ProfileKeyManager({ response(pair()) }, null, { now }, Runnable::run)
        online.secureChat.login(true, false)
        online.secureChat.tick()
        online.assertPacket(SessionDataC2SP::class.java)
    }

    fun `preparation deletes the profile key file with key management off`() {
        val home = RunConfiguration.home
        val directory = Files.createTempDirectory("profilekeys")
        val (session, _) = session()
        try {
            RunConfiguration.home = directory
            val file = ProfileKeyManager.profileKeyFile(session.account)
            file.parentFile.mkdirs()
            file.writeText("{}")
            val delegate = session.profiles.session.signature.javaClass.declaredFields.first { it.name.startsWith("disableKeys") }.apply { isAccessible = true }.get(session.profiles.session.signature) as AbstractProfileDelegate<Boolean>
            try {
                delegate.set(true)
                session.player.keyManagement.startPending()
                assertFalse(file.exists())

                file.writeText("{}")
                delegate.set(false)
                ClientOptions.offlineDeveloperMode = true
                session.player.keyManagement.startPending()
                assertFalse(file.exists())
            } finally {
                delegate.set(false)
                ClientOptions.offlineDeveloperMode = false
            }
        } finally {
            RunConfiguration.home = home
            directory.toFile().deleteRecursively()
        }
    }

    fun `login reset and toast`() {
        val (session, _) = session()
        val toasts = mutableListOf<SystemToastEvent>()
        session.events.listen<SystemToastEvent> { toasts += it }
        session.secureChat.keys = Keys(false)
        session.secureChat.local = LocalChatSession(UUID.randomUUID(), pair())
        session.secureChat.login(false, true)
        assertNull(session.secureChat.local)
        assertFalse(session.secureChat.enforce)
        assertFalse(session.secureChat.enforced)
        assertEquals(toasts.size, 1)
        assertEquals(toasts[0].time, 10000L)
        session.secureChat.login(false, false)
        assertEquals(toasts.size, 1)

        session.secureChat.keys = Keys(true)
        session.secureChat.login(false, true)
        assertTrue(session.secureChat.enforce)
        assertTrue(session.secureChat.enforced)
    }

    fun `bad chat index`() {
        val (session, _) = session()
        val error = expectThrows { session.chatPacket(1).handle(session) }
        assertEquals((error as ChatDisconnectException).reason, "multiplayer.disconnect.bad_chat_index")
    }

    fun `packed signatures`() {
        val (session, _) = session()
        val a = MessageSignature(ByteArray(256) { 1 })
        session.secureChat.cache.push(listOf(a), MessageSignature(ByteArray(256) { 2 }))
        assertEquals(session.secureChat.cache.unpack(read(session, "02", ::HideMessageS2CP).signature), a)
        assertEquals(session.secureChat.cache.unpack(read(session, "00 ${repeat("05", 256)}", ::HideMessageS2CP).signature), MessageSignature(ByteArray(256) { 5 }))
        assertThrows(IllegalArgumentException::class.java) { read(session, "81 01", ::HideMessageS2CP).handle(session) }
        val empty = expectThrows { read(session, "05", ::HideMessageS2CP).handle(session) }
        assertEquals((empty as ChatDisconnectException).reason, "multiplayer.disconnect.invalid_packet")
        val chat = expectThrows { session.chatPacket(0, lastSeen = listOf("10")).handle(session) }
        assertEquals((chat as ChatDisconnectException).reason, "multiplayer.disconnect.invalid_packet")
    }

    fun `inline decoration parameter`() {
        val (session, _) = session()
        val type = PlayPacketTestUtil.buffer(session, "00 ${str("k")} 01 07 00 ${str("k")} 00 00").readChatType()
        assertEquals(type.chat.parameters, listOf(ChatParameter.SENDER))
    }

    fun `enforcing sender without session`() {
        val (session, messages) = session()
        session.secureChat.keys = Keys(true)
        session.secureChat.login(false, true)
        session.steve()
        val signature = signed(UUID.randomUUID(), 0, "hi")
        session.chatPacket(0, signature = signature).handle(session)
        val error = messages.single() as ChatErrorMessage
        assertEquals(error.text.message, "<Steve> Chat validation error")
        val content = ChatTrust.segments(error.text).last() as TextComponent
        assertEquals(content.color, ChatColors.RED)
        assertTrue(FormattingCodes.ITALIC in content.formatting)
        assertEquals(session.secureChat.tracker.offset, 1)
        assertTrue(session.secureChat.tracker.generate().lastSeen.entries.isEmpty())
    }

    fun `delayed chat error is not deleted`() {
        val (session, messages) = session()
        val chat = session.profiles.gui.chat
        chat.delay = 1.0
        try {
            session.secureChat.keys = Keys(true)
            session.secureChat.login(false, true)
            val deleted = mutableListOf<MessageSignature>()
            session.events.listen<ChatDeleteEvent> { deleted += MessageSignature(it.signature) }
            val signature = signed(UUID.randomUUID(), 0, "hi")
            session.chatPacket(0, signature = signature).handle(session)
            assertEquals(session.chat.queue.size, 1)
            read(session, "01", ::HideMessageS2CP).handle(session)
            assertEquals(session.chat.queue.size, 1)
            assertEquals(deleted, listOf(signature))
            assertEquals(session.secureChat.tracker.offset, 0)
            session.chat.queue.flush()
            assertTrue(messages.single() is ChatErrorMessage)
            assertEquals(session.secureChat.tracker.offset, 1)
        } finally {
            chat.delay = 0.0
        }
    }

    fun `delayed message is deleted`() {
        val (session, messages) = session()
        val chat = session.profiles.gui.chat
        chat.delay = 1.0
        try {
            val id = session.secureSteve()
            session.chatPacket(0, signature = signed(id, 0, "hi")).handle(session)
            assertEquals(session.chat.queue.size, 1)
            read(session, "01", ::HideMessageS2CP).handle(session)
            assertEquals(session.chat.queue.size, 0)
            session.chat.queue.flush()
            assertTrue(messages.isEmpty())
            assertEquals(session.secureChat.tracker.offset, 0)
        } finally {
            chat.delay = 0.0
        }
    }

    fun `not enforcing sender without session`() {
        val (session, messages) = session()
        session.secureChat.keys = Keys(true)
        session.secureChat.login(false, false)
        session.steve()
        session.chatPacket(0, signature = signed(UUID.randomUUID(), 0, "hi")).handle(session)
        val message = messages.single() as SignedChatMessage
        assertEquals(message.text.message, "<Steve> hi")
        assertEquals(message.trust, ChatTrust.NOT_SECURE)
        assertNull(message.signature)
        assertEquals(session.secureChat.tracker.offset, 0)
    }

    private fun PlaySession.secureSteve(): UUID {
        val id = UUID.randomUUID()
        steve(MessageValidator.KeyBased(PlayerPublicKey(now.plusSeconds(86400L), keys.public, byteArrayOf())), RemoteChatSession(id, PlayerPublicKey(now.plusSeconds(86400L), keys.public, byteArrayOf())))
        return id
    }

    fun `secure message`() {
        val (session, messages) = session()
        val id = session.secureSteve()
        val signature = signed(id, 0, "hi", millis = now.toEpochMilli() - 5 * 60 * 1000)
        session.chatPacket(0, signature = signature, millis = now.toEpochMilli() - 5 * 60 * 1000).handle(session)
        val message = messages.single() as SignedChatMessage
        assertEquals(message.trust, ChatTrust.SECURE)
        assertEquals(MessageSignature(message.signature!!), signature)
        assertEquals(session.secureChat.tracker.generate().lastSeen.entries, listOf(signature))
    }

    fun `only show secure chat`() {
        val (session, messages) = session()
        val chat = session.profiles.gui.chat
        chat.onlyShowSecureChat = true
        try {
            val id = session.secureSteve()
            session.chatPacket(0, signature = signed(id, 0, "hi"), unsigned = text("hello")).handle(session)
            val first = messages.single() as SignedChatMessage
            assertEquals(first.text.message, "<Steve> hi")
            assertEquals(first.trust, ChatTrust.SECURE)

            session.chatPacket(1, index = 1, signature = signed(id, 1, "hi"), unsigned = font("hi", "minecraft:uniform")).handle(session)
            val second = messages.last() as SignedChatMessage
            assertEquals(second.text.message, "<Steve> hi")
            assertEquals(second.trust, ChatTrust.MODIFIED)

            session.tabList.uuid[steve]!!.validator = MessageValidator.AcceptUnsigned
            session.chatPacket(2, signature = signed(id, 2, "hi")).handle(session)
            assertEquals(messages.size, 2)
            assertEquals(session.secureChat.tracker.offset, 2)
        } finally {
            chat.onlyShowSecureChat = false
        }
    }

    fun `initialize chat`() {
        val (session, _) = session()
        val entry = session.steve()
        val data = RemoteChatSession(UUID.randomUUID(), PlayerPublicKey(now, keys.public, byteArrayOf(9)))
        session.secureChat.keys = Keys(true)
        session.secureChat.initialize(entry, session.secureChat.verified(steve, data))
        assertEquals(entry.chatSession, data)
        assertTrue(entry.validator is MessageValidator.KeyBased)
        session.secureChat.keys = Keys(true, accept = false)
        session.secureChat.initialize(entry, session.secureChat.verified(steve, data))
        assertNull(entry.chatSession)
        assertEquals(entry.validator, MessageValidator.AcceptUnsigned)
    }

    fun `reconfiguration acknowledges`() {
        val (session, _) = session()
        session.secureChat.tracker.track(MessageSignature(ByteArray(256)), true)
        session.secureChat.reconfigure()
        assertEquals(session.assertPacket(MessageAcknowledgementC2SP::class.java).offset, 1)
        session.secureChat.reconfigure()
        session.assertNoPacket()
    }

    private fun expectThrows(block: () -> Unit): Throwable {
        try {
            block()
        } catch (error: Throwable) {
            return error
        }
        throw AssertionError("Expected an exception")
    }

    private class Keys(private val present: Boolean, private val accept: Boolean = true) : ProfileKeySet {
        override val empty get() = !present
        override fun verify(payload: ByteArray, signature: ByteArray) = accept
    }

    companion object {
        private val TEMPLATES = mapOf(
            "chat.type.text" to "<%s> %s",
            "chat.type.text.narrate" to "%s says %s",
            "chat.validation_error" to "Chat validation error",
        )

        val TRANSLATOR = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
                val template = TEMPLATES[key?.path] ?: return null
                return PlaceholderUtil.format(template, parent, restricted, *data)
            }
        }
    }
}
