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

package org.libreblock.data.chat.signature

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.client.server.ServerPinger
import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.nodes.SessionNode
import org.libreblock.commands.parser.minecraft.message.MessageParser
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.GUIProfileManager
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.chat.signature.signer.MessageSigningUtil
import org.libreblock.data.entities.entities.player.local.PlayerPrivateKey
import org.libreblock.data.entities.entities.player.local.ProfileKeyManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.SignChatScreen
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.SessionDataC2SP
import org.libreblock.protocol.packets.c2s.play.chat.ChatCommandSignedC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.chat.SignedChatMessageC2SP
import org.libreblock.protocol.packets.s2c.common.KickS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.status.ServerStatus
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.time.Instant
import java.util.*
import java.util.concurrent.Executor
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The Sign Chat Messages option, off by default, and the prompt on servers that want signed chat. */
@Test(groups = ["signature"])
class SignChatTest {
    private val keys: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val now = Instant.ofEpochMilli(1_000_000_000L)
    private val pair = PlayerPrivateKey(keys.private, PlayerPublicKey(now.plusSeconds(86400L), keys.public, byteArrayOf(1)), now.plusSeconds(3600L))
    private val noKey by lazy { IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("chat.signing.no_key")).message }
    private val blocked by lazy { IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("chat.signing.blocked")).message }
    private val kicked by lazy { IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("chat.signing.kicked")).message }

    private object PresentKeys : ProfileKeySet {
        override val empty get() = false
        override fun verify(payload: ByteArray, signature: ByteArray) = false
    }

    private object AbsentKeys : ProfileKeySet {
        override val empty get() = true
        override fun verify(payload: ByteArray, signature: ByteArray) = false
    }

    @BeforeClass(alwaysRun = true)
    fun language() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
    }

    private class Setup(val session: PlaySession, val messages: MutableList<ChatMessage>) {
        var prompts = 0
        val saved = mutableListOf<ServerData>()
        val chat get() = session.secureChat
    }

    /** A session with its own profiles and a key pair that [fetch] yields through [executor] at [clock]; [ready] consumes the first preparation. */
    private fun setup(
        server: ServerData? = null,
        fetch: () -> Map<String, Any>? = { response() },
        executor: Executor = Executor { it.run() },
        ready: Boolean = true,
        clock: () -> Instant = { now },
        save: ((ServerData) -> Unit)? = null,
        profileKeys: ProfileKeySet = PresentKeys,
    ): Setup {
        val session = PlayPacketTestUtil.session()
        session::profiles.forceSet(createProfiles())
        session.language = SecureChatSessionTest.TRANSLATOR
        session::util.forceSet(SessionUtil(session))
        session.server = server
        val root = SessionNode()
        root.addChild(LiteralNode("say").addChild(ArgumentNode("message", MessageParser, executable = true)))
        root.addChild(LiteralNode("spawn", executable = true))
        session.commands = root
        val messages = mutableListOf<ChatMessage>()
        session.events.listen<ChatMessageEvent> { messages += it.message }
        lateinit var setup: Setup
        session::secureChat.forceSet(SecureChat(session, { setup.prompts++ }, { setup.saved += it; save?.invoke(it) }))
        setup = Setup(session, messages)
        session.secureChat.clock = { now }
        session.secureChat.keys = profileKeys
        session.player.keyManagement.manager = ProfileKeyManager(fetch, null, clock, executor)
        if (ready) {
            session.player.keyManagement.startPending()
            session.secureChat.tick()
        }
        return setup
    }

    private fun response(pair: PlayerPrivateKey = this.pair) = mapOf<String, Any>(
        "keyPair" to mapOf("privateKey" to Base64.getEncoder().encodeToString(pair.private.encoded), "publicKey" to Base64.getEncoder().encodeToString(pair.playerKey.publicKey.encoded)),
        "publicKeySignatureV2" to Base64.getEncoder().encodeToString(pair.playerKey.signature),
        "expiresAt" to pair.playerKey.expiresAt.toString(),
        "refreshedAfter" to pair.refreshAfter.toString(),
    )

    private fun PlaySession.type(text: String) = ChatNode.CHAT.execute(CommandReader(text), CommandStack(this))

    private fun assertSigned(session: PlaySession, message: String, index: Int = 0) {
        val packet = session.assertPacket(SignedChatMessageC2SP::class.java)
        assertEquals(packet.message.decodeToString(), message)
        val local = session.secureChat.local!!
        assertTrue(MessageSigningUtil.verify(keys.public, MessageSignature(packet.signature!!), MessageLink(index, session.player.uuid, local.sessionId), MessageBody(message, packet.time, packet.salt, LastSeenMessageList.EMPTY)))
    }

    /** The chat session update, which must come before any signed message. */
    private fun assertSession(session: PlaySession, pair: PlayerPrivateKey = this.pair) = assertEquals(session.assertPacket(SessionDataC2SP::class.java).publicKey, pair.playerKey)

    /** Decodes and handles a play kick on a connection in the play state; returns the reason of the fired event. */
    private fun kick(session: PlaySession, reason: String) = kickRaw(session, PlayPacketTestUtil.text(reason))

    /** [kick] with the translatable reason [key]. */
    private fun kickTranslated(session: PlaySession, key: String): String {
        fun string(text: String) = "%04x".format(text.length) + text.encodeToByteArray().joinToString("") { "%02x".format(it) }
        return kickRaw(session, ("0a08" + string("translate") + string(key) + "00").chunked(2).joinToString(" "))
    }

    private fun kickRaw(session: PlaySession, reason: String): String {
        session::connection.forceSet(NetworkConnection(ServerAddress("test"), false).apply { state = ProtocolStates.PLAY })
        var fired: String? = null
        session.events.listen<KickEvent> { fired = it.reason.message }
        read(session, reason, ::KickS2CP).handle(session)
        return fired!!
    }

    /** Runs [test] with the GUI of a started client. */
    private fun client(test: (GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            awaitFrames(gui, 2)
            test(gui)
        } finally {
            client.stop()
        }
    }

    private fun fire(gui: GUIRenderer, action: () -> Unit) {
        gui.context.rendering.runOnRenderThread(action)
        awaitFrames(gui, 1)
    }

    private fun awaitFrames(gui: GUIRenderer, frames: Int) {
        val start = gui.context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (gui.context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    /** Pushes the prompt answering to [session]. */
    private fun prompt(gui: GUIRenderer, session: PlaySession): SignChatScreen {
        lateinit var screen: SignChatScreen
        fire(gui) { screen = SignChatScreen(gui, session.secureChat::choose).apply { show() } }
        assertNotNull(gui.gui.find(screen))
        return screen
    }

    fun `a kick for another cause has no note about signing`() {
        val session = setup().session
        session.type("hello")
        for (key in listOf("multiplayer.disconnect.server_shutdown", "multiplayer.disconnect.kicked", "multiplayer.disconnect.idling", "disconnect.timeout")) {
            assertFalse(kicked in kickTranslated(session, key), key)
        }
        for (key in listOf("multiplayer.disconnect.unsigned_chat", "multiplayer.disconnect.chat_validation_failed", "multiplayer.disconnect.generic", "plugin.kick")) {
            assertTrue(kickTranslated(session, key).endsWith(kicked), key)
        }
    }

    fun `off by default`() {
        val setup = setup()
        val session = setup.session
        assertFalse(createProfiles().gui.chat.signChat)
        assertFalse(session.secureChat.signing)
        session.assertNoPacket()
        session.secureChat.use(pair)
        session.assertNoPacket()
        assertNull(session.secureChat.local)
    }

    fun `unsigned chat and commands by default`() {
        val (session, messages) = setup().let { it.session to it.messages }
        session.secureChat.local = LocalChatSession(UUID.randomUUID(), pair)
        session.type("hello")
        assertNull(session.assertPacket(SignedChatMessageC2SP::class.java).signature)
        session.type("/say hi")
        assertTrue(session.assertPacket(ChatCommandSignedC2SP::class.java).signature.isEmpty())
        session.assertNoPacket()
        assertTrue(messages.isEmpty())
    }

    fun `prompt on a server enforcing secure chat at login`() {
        val setup = setup()
        setup.chat.login(false, true)
        setup.session.type("hello")
        setup.session.assertNoPacket()
        assertEquals(setup.prompts, 1)
        setup.session.type("/spawn")
        setup.session.assertNoPacket()
        assertEquals(setup.prompts, 2)
    }

    fun `status enforcing flag does not enforce secure chat`() {
        val server = ServerData("A", "a")
        ServerPinger.apply(server, ServerStatus(mapOf("enforcesSecureChat" to true)))
        val setup = setup(server)
        setup.chat.login(false, false)
        setup.session.type("hello")
        assertNull(setup.session.assertPacket(SignedChatMessageC2SP::class.java).signature)
        assertEquals(setup.prompts, 0)
    }

    fun `login flag without profile keys does not enforce secure chat`() {
        val setup = setup(profileKeys = AbsentKeys)
        setup.chat.login(false, true)
        setup.session.type("hello")
        assertNull(setup.session.assertPacket(SignedChatMessageC2SP::class.java).signature)
        assertEquals(setup.prompts, 0)
    }

    fun `a ping reset after an enforcing status does not enforce secure chat`() {
        val server = ServerData("A", "a")
        ServerPinger.apply(server, ServerStatus(mapOf("enforcesSecureChat" to true)))
        server.resetPing()
        val setup = setup(server)
        setup.chat.login(false, false)
        setup.session.type("hello")
        assertNull(setup.session.assertPacket(SignedChatMessageC2SP::class.java).signature)
        assertEquals(setup.prompts, 0)
    }

    fun `no prompt on a server without secure chat`() {
        val setup = setup(ServerData("A", "a"))
        setup.chat.login(false, false)
        setup.session.type("hello")
        assertNull(setup.session.assertPacket(SignedChatMessageC2SP::class.java).signature)
        assertEquals(setup.prompts, 0)
    }

    fun `sign on this server is remembered`() {
        val server = ServerData("A", "a")
        val setup = setup(server)
        val session = setup.session
        session.secureChat.login(false, true)
        session.type("hello")
        session.assertNoPacket()
        session.secureChat.choose(SigningChoices.SIGN)
        session.assertNoPacket()
        assertFalse(server.signChat)
        session.secureChat.tick()
        assertSession(session)
        assertSigned(session, "hello")
        session.assertNoPacket()
        assertTrue(server.signChat)
        assertEquals(setup.saved, listOf(server))

        val next = setup(server)
        assertSession(next.session)
        next.session.secureChat.login(true, true)
        next.session.secureChat.tick()
        assertSession(next.session)
        next.session.type("again")
        assertSigned(next.session, "again")
        assertEquals(next.prompts, 0)
    }

    fun `the remembered answer survives the server list save`() {
        val directory = Files.createTempDirectory("sign-chat")
        try {
            val list = ServerList(directory)
            list.add(ServerData("A", "a"), false)
            list.add(ServerData("B", "b"), false)
            list.save()
            val server = ServerData("A", "a")
            val setup = setup(server, save = { ServerList.saveSingle(it, directory).get() })
            setup.chat.login(false, true)
            setup.session.type("hello")
            setup.chat.choose(SigningChoices.SIGN)
            setup.chat.tick()
            assertTrue(server.signChat)
            val loaded = ServerList(directory).apply { load() }
            assertTrue(loaded["a"]!!.signChat)
            assertFalse(loaded["b"]!!.signChat)
            assertTrue(ServerData("C", "c").apply { copyFrom(loaded["a"]!!) }.signChat)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    fun `sign for this session only`() {
        val server = ServerData("A", "a")
        val setup = setup(server)
        val session = setup.session
        session.secureChat.login(false, true)
        session.type("/say hi")
        session.assertNoPacket()
        session.secureChat.choose(SigningChoices.SESSION)
        session.assertNoPacket()
        session.secureChat.tick()
        assertSession(session)
        val command = session.assertPacket(ChatCommandSignedC2SP::class.java)
        assertEquals(command.signature.map { it.first }, listOf("message"))
        session.type("hello")
        assertSigned(session, "hello", 1)
        assertFalse(server.signChat)

        val next = setup(server)
        next.session.secureChat.login(false, true)
        next.session.type("hello")
        next.session.assertNoPacket()
        assertEquals(next.prompts, 1)
    }

    fun `the held message waits for a key pair still loading`() {
        val queued = mutableListOf<Runnable>()
        val setup = setup(ServerData("A", "a"), executor = { queued.add(it) }, ready = false)
        val session = setup.session
        session.secureChat.login(true, true)
        session.type("hello")
        session.secureChat.choose(SigningChoices.SESSION)
        session.secureChat.tick()
        session.type("second")
        session.type("/spawn")
        session.assertNoPacket()
        assertTrue(queued.isNotEmpty())
        while (queued.isNotEmpty()) queued.removeAt(0).run()
        session.assertNoPacket()
        session.secureChat.tick()
        assertSession(session)
        assertSigned(session, "hello")
        assertSigned(session, "second", 1)
        assertEquals(session.assertPacket(CommandC2SP::class.java).command, "spawn")
        session.assertNoPacket()
        assertFalse(session.secureChat.sentUnsigned)
    }

    fun `a failed key pair drops the held message`() {
        val setup = setup(ServerData("A", "a"), fetch = { null })
        val session = setup.session
        session.secureChat.login(true, true)
        session.secureChat.tick()
        session.type("hello")
        session.secureChat.choose(SigningChoices.SESSION)
        session.assertNoPacket()
        session.secureChat.tick()
        session.assertNoPacket()
        assertEquals(setup.messages.single().text.message, noKey)
        assertNull(session.secureChat.choice)
        session.secureChat.tick()
        session.assertNoPacket()
        session.type("again")
        session.assertNoPacket()
        assertEquals(setup.prompts, 2)
        assertFalse(session.secureChat.sentUnsigned)
    }

    fun `turning the option on mid-session sends the chat session`() {
        val setup = setup()
        val session = setup.session
        session.secureChat.login(true, false)
        session.secureChat.tick()
        session.type("before")
        assertNull(session.assertPacket(SignedChatMessageC2SP::class.java).signature)
        session.secureChat.tick()
        session.assertNoPacket()
        session.profiles.gui.chat.signChat = true
        session.secureChat.tick()
        assertSession(session)
        session.secureChat.tick()
        session.assertNoPacket()
        session.type("after")
        assertSigned(session, "after")
    }

    fun `keep chat off blocks sending`() {
        val setup = setup(ServerData("A", "a"))
        val session = setup.session
        session.secureChat.login(false, true)
        session.type("hello")
        session.secureChat.choose(SigningChoices.OFF)
        session.assertNoPacket()
        assertEquals(setup.messages.single().text.message, blocked)
        session.type("again")
        session.type("/spawn")
        assertFalse(session.util.runCommand("spawn"))
        session.assertNoPacket()
        assertEquals(setup.messages.size, 4)
        assertEquals(setup.prompts, 1)
        assertFalse(session.server!!.signChat)
        assertFalse(session.secureChat.sentUnsigned)
    }

    fun `unprompted commands wait for the prompt`() {
        val setup = setup(ServerData("A", "a"))
        val session = setup.session
        session.secureChat.login(false, true)
        assertFalse(session.util.runCommand("say hi"))
        assertFalse(session.util.runCommand("spawn"))
        session.assertNoPacket()
        assertEquals(setup.prompts, 1)
        session.secureChat.choose(SigningChoices.SESSION)
        session.assertNoPacket()
        session.secureChat.tick()
        assertSession(session)
        assertEquals(session.assertPacket(CommandC2SP::class.java).command, "spawn")
        assertFalse(session.secureChat.sentUnsigned)

        val open = setup(ServerData("B", "b"))
        open.chat.login(false, false)
        assertTrue(open.session.util.runCommand("spawn"))
        assertEquals(open.session.assertPacket(CommandC2SP::class.java).command, "spawn")
        assertTrue(open.chat.sentUnsigned)
    }

    fun `an unparsed command waits for the prompt`() {
        val setup = setup(ServerData("A", "a"))
        val session = setup.session
        session.secureChat.login(false, true)
        assertThrows(IllegalArgumentException::class.java) { session.util.sendCommand("/unknown", CommandStack(session)) }
        session.assertNoPacket()
        assertEquals(setup.prompts, 1)
        session.secureChat.choose(SigningChoices.SESSION)
        session.secureChat.tick()
        assertSession(session)
        assertEquals(session.assertPacket(CommandC2SP::class.java).command, "unknown")
    }

    fun `kick after unsigned chat names the option`() {
        val session = setup().session
        assertEquals(kick(session, "Kicked"), "Kicked")

        val chat = setup().session
        chat.type("hello")
        chat.assertPacket(SignedChatMessageC2SP::class.java)
        assertEquals(kick(chat, "Kicked"), "Kicked\n\n" + kicked)

        val command = setup().session
        command.type("/spawn")
        assertEquals(command.assertPacket(CommandC2SP::class.java).command, "spawn")
        assertTrue(kick(command, "Kicked").endsWith(kicked))
        val reason = TextComponent("Kicked")
        assertTrue(command.secureChat.kickReason(reason).message.startsWith("Kicked"))
    }

    fun `a server older than signed chat gets no kick note`() {
        val session = setup().session
        (session.connection as TestNetwork).serverProtocol = 758
        session.type("hello")
        session.assertPacket(SignedChatMessageC2SP::class.java)
        val reason = TextComponent("Kicked")
        assertSame(session.secureChat.kickReason(reason), reason)
    }

    fun `the kick note stays after turning the option on`() {
        val session = setup().session
        session.type("hello")
        session.assertPacket(SignedChatMessageC2SP::class.java)
        session.profiles.gui.chat.signChat = true
        assertTrue(kick(session, "Kicked").endsWith(kicked))
    }

    fun `signing option keeps secure chat`() {
        val setup = setup(ready = false)
        val session = setup.session
        session.profiles.gui.chat.signChat = true
        session.player.keyManagement.startPending()
        session.secureChat.tick()
        assertSession(session)
        session.secureChat.login(true, true)
        session.secureChat.tick()
        assertSession(session)
        session.type("hello")
        assertSigned(session, "hello")
        session.type("/spawn")
        session.assertPacket(CommandC2SP::class.java)
        val reason = TextComponent("Kicked")
        assertSame(session.secureChat.kickReason(reason), reason)
        assertEquals(kick(session, "Kicked"), "Kicked")
        assertEquals(setup.prompts, 0)
    }

    fun `prompt buttons answer in order`() = client { gui ->
        for ((index, choice) in SigningChoices.entries.withIndex()) {
            val setup = setup(ServerData("A", "a"))
            val session = setup.session
            session.secureChat.login(false, true)
            session.type("hello")
            val screen = prompt(gui, session)
            assertEquals(screen.buttons.size, 3)
            fire(gui) { screen.buttons[index].submit() }
            assertNull(gui.gui.find(screen))
            assertEquals(session.secureChat.choice, choice)
            session.assertNoPacket()
            session.secureChat.tick()
            if (choice == SigningChoices.OFF) {
                session.assertNoPacket()
            } else {
                assertSession(session)
                assertSigned(session, "hello")
            }
            assertEquals(session.server!!.signChat, choice == SigningChoices.SIGN)
        }
    }

    fun `closing the prompt drops the message`() = client { gui ->
        val setup = setup(ServerData("A", "a"))
        val session = setup.session
        session.secureChat.login(true, true)
        session.secureChat.tick()
        session.type("hello")
        val screen = prompt(gui, session)
        fire(gui) { gui.gui.pop() }
        assertNull(gui.gui.find(screen))
        assertNull(session.secureChat.choice)
        session.profiles.gui.chat.signChat = true
        session.secureChat.tick()
        assertSession(session)
        session.assertNoPacket()
        session.type("next")
        assertSigned(session, "next")
    }

    fun `signing without a key pair blocks chat where the server wants it signed`() {
        val setup = setup(ServerData("A", "a"), fetch = { null })
        val session = setup.session
        session.secureChat.login(true, true)
        session.secureChat.tick()
        session.profiles.gui.chat.signChat = true
        session.secureChat.tick()
        session.assertNoPacket()
        session.type("hello")
        session.secureChat.tick()
        session.assertNoPacket()
        assertEquals(setup.messages.single().text.message, noKey)
        session.type("/spawn")
        assertFalse(session.util.runCommand("spawn"))
        session.secureChat.tick()
        session.assertNoPacket()
        assertEquals(setup.messages.map { it.text.message }, listOf(noKey, noKey))
        assertEquals(setup.prompts, 0)
        assertFalse(session.secureChat.sentUnsigned)

        session.profiles.gui.chat.signChat = false
        session.type("again")
        session.assertNoPacket()
        assertEquals(setup.prompts, 1)
    }

    fun `always sign is saved when no message is held`() {
        val server = ServerData("A", "a")
        val setup = setup(server)
        val session = setup.session
        session.secureChat.login(true, true)
        session.secureChat.tick()
        session.secureChat.choose(SigningChoices.SIGN)
        assertSession(session)
        session.assertNoPacket()
        assertTrue(server.signChat)
        assertEquals(setup.saved, listOf(server))
    }

    fun `a key pair is refreshed only with a chat session`() {
        val other = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        var time = now
        val fresh = PlayerPrivateKey(other.private, PlayerPublicKey(now.plusSeconds(90000L), other.public, byteArrayOf(2)), now.plusSeconds(10800L))
        val responses = mutableListOf(response(), response(fresh))
        val setup = setup(fetch = { responses.removeAt(0) }, clock = { time })
        val session = setup.session
        session.secureChat.login(true, false)
        session.secureChat.tick()
        assertEquals(session.player.keyManagement.pair, pair)
        time = now.plusSeconds(7200L)
        session.secureChat.tick()
        assertEquals(session.player.keyManagement.pair, pair)
        assertEquals(responses.size, 1)
        session.profiles.gui.chat.signChat = true
        session.secureChat.tick()
        assertSession(session, pair)
        session.secureChat.tick()
        assertEquals(session.player.keyManagement.pair, fresh)
        assertSession(session, fresh)
        assertTrue(responses.isEmpty())
    }

    fun `chat signed without a chat session counts as unsigned`() {
        val setup = setup(fetch = { null })
        val session = setup.session
        session.profiles.gui.chat.signChat = true
        session.secureChat.login(true, false)
        session.secureChat.tick()
        session.type("hello")
        assertNull(session.assertPacket(SignedChatMessageC2SP::class.java).signature)
        assertTrue(session.secureChat.sentUnsigned)
    }

    fun `the option saves and reloads`() {
        val name = "SignChatTest" + UUID.randomUUID().toString().take(8)
        val profile = GUIProfileManager.create(name)
        val file = (profile.storage as FileStorage).path
        try {
            assertFalse(profile.chat.signChat)
            profile.chat.signChat = true
            GUIProfileManager.save(profile)
            val data = Jackson.MAPPER.readTree(file) as ObjectNode
            val loaded = GUIProfileManager.load(FileStorage(name, GUIProfileManager, file), data)
            assertTrue(loaded.chat.signChat)
            profile.chat.signChat = false
            GUIProfileManager.save(profile)
            assertFalse(GUIProfileManager.load(FileStorage(name, GUIProfileManager, file), Jackson.MAPPER.readTree(file) as ObjectNode).chat.signChat)
        } finally {
            file.delete()
        }
    }
}
