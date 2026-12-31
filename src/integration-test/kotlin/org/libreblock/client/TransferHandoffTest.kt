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

package org.libreblock.client

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.ChannelPromise
import io.netty.handler.timeout.ReadTimeoutException
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.server.ActivationState
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.client.account.AccountRefresh
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.client.resourcepack.PackService
import org.libreblock.client.server.ServerData
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.dialog.DialogType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ResourcePackScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.input.interaction.spectator.SpectatorMenu
import org.libreblock.modding.event.events.session.play.PlaySessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.listener.EventListener
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.netty.packet.receiver.C2SPacketListener
import org.libreblock.protocol.network.network.client.netty.pipeline.ConfigurationHold
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.TransferStates
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.terminal.cli.CLI
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.lang.ref.WeakReference
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.DeflaterOutputStream
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Cookies and server transfers through a real connection: a fake server sends the packets, the client decodes and dispatches them as it would online and hands the session off to the next connection.
 * Holding the receiver keeps every packet waiting after it was accepted, as a busy game thread would.
 */
@Test(groups = ["network"], singleThreaded = true)
class TransferHandoffTest {
    private val key = "example:a"

    fun `a held store, transfer and later store survive the server hanging up and the destination login reads the earlier value`() = withClient { client, gui ->
        handoff(client, gui, ProtocolStates.PLAY) { source, destination, first ->
            val receiver = first.network.client!!.receiver
            receiver.paused = true
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(3)) }
            source.hangUp()

            until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
            until("old connection closed") { !first.network.active }
            awaitFrames(client.context, 2)
            // Accepted but not run: the old value, no disconnect, no next connection.
            assertEquals(first.cookies[ResourceLocation.of(key)], byteArrayOf(1))
            assertEquals(client.state, ClientStates.CONNECTING)
            assertTrue(screen<DisconnectedScreen>(gui) == null)
            receiver.paused = false
        }
    }

    fun `the next connection speaks the protocol of the destination`() = withClient { client, gui ->
        handoff(client, gui, ProtocolStates.PLAY, protocol = 766) { source, destination, _ ->
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
        }
    }

    fun `a configuration transfer clears the downloaded packs`() = withClient { client, gui ->
        handoff(client, gui, ProtocolStates.CONFIGURATION, kept = false) { source, destination, first ->
            val receiver = first.network.client!!.receiver
            receiver.paused = true
            source.send(STORE[ProtocolStates.CONFIGURATION]!!) { store(byteArrayOf(2)) }
            source.send(TRANSFER[ProtocolStates.CONFIGURATION]!!) { transfer(destination.port) }
            source.send(STORE[ProtocolStates.CONFIGURATION]!!) { store(byteArrayOf(3)) }
            source.hangUp()
            until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
            until("old connection closed") { !first.network.active }
            receiver.paused = false
        }
    }

    fun `a transfer after reconfiguration clears the downloaded packs`() = withClient { client, gui ->
        handoff(client, gui, ProtocolStates.PLAY, kept = false) { source, destination, first ->
            source.send(START_CONFIGURATION)
            assertEquals(source.read()!!.id, CONFIGURATION_ACKNOWLEDGED)
            source.send(STORE[ProtocolStates.CONFIGURATION]!!) { store(byteArrayOf(2)) }
            source.send(TRANSFER[ProtocolStates.CONFIGURATION]!!) { transfer(destination.port) }
        }
    }

    fun `consecutive dialog packets share frames in play and configuration`() = withClient(active = true) { client, gui ->
        FakeServer().use { source ->
            val session = connected(client, gui, source)
            val count = 128
            for (state in listOf(ProtocolStates.PLAY, ProtocolStates.CONFIGURATION)) {
                val packets = List(count) { dialog(session, state, "Notice $it") }
                val start = client.context.renderStats.totalFrames
                source.sendAll(packets)
                source.ping(session, state)
                val frames = client.context.renderStats.totalFrames - start
                assertEquals(screen<DialogScreen>(gui)?.dialog?.title?.message, "Notice ${count - 1}")
                assertTrue(frames < count / 2, "$state used $frames frames for $count dialogs")

                source.sendAll(listOf(dialog(session, state, "Cleared"), Frame(id(session, state, "clear_dialog"), byteArrayOf())))
                source.ping(session, state)
                if (state == ProtocolStates.PLAY) {
                    assertNotNull(screen<ConnectScreen>(gui))
                    source.sendAll(listOf(dialog(session, state, "Before reconfiguration"), Frame(START_CONFIGURATION, byteArrayOf())))
                    assertEquals(source.next(session).id, CONFIGURATION_ACKNOWLEDGED)
                } else {
                    assertNotNull(screen<ReconfigureScreen>(gui))
                }
            }
            source.send(id(session, ProtocolStates.CONFIGURATION, "disconnect")) { writeBareByteArray(nbtString("End of test")) }
            assertReason(client, gui, "End of test")
        }
    }

    fun `opening a dialog that throws skips the rest of its bundle and reports the packet`() = withClient(active = true) { client, gui ->
        FakeServer().use { source ->
            val session = connected(client, gui, source)
            val state = ProtocolStates.PLAY
            val notice = DialogCodec.decode(mapOf("type" to "notice", "title" to "Broken"), session.registries)
            val broken = notice.copy(type = DialogType.MultiAction(listOf((notice.type as DialogType.Notice).action), null, 0))
            session::dialogs.forceSet(DialogRegistry { _, _ -> broken })
            session.dialogs.entries = listOf(ResourceLocation.of("test:broken") to null)

            val delimiter = Frame(BUNDLE_DELIMITER, byteArrayOf())
            val fail = Frame(id(session, state, "show_dialog"), byteArrayOf(1))
            val later = Frame(STORE.getValue(state), OutByteBuffer().apply { store(byteArrayOf(2)) }.toArray())
            source.sendAll(listOf(delimiter, dialog(session, state, "First"), fail, later, delimiter, Frame(KICK, nbtString("Later kick"))))

            assertReason(client, gui, ScreenText.tr(client.context, "disconnect.packetError").message)
            val error = session.error as PacketHandleException
            assertEquals(error.packet, "show_dialog" to state)
            assertTrue(error.cause is ArithmeticException)
            assertNotNull(screen<DisconnectedScreen>(gui)!!.openReports)
            assertEquals(session.cookies[ResourceLocation.of(key)], byteArrayOf(1))
        }
    }

    fun `a malformed registered dialog is ignored while rendering is held`() = withClient(active = true) { client, gui ->
        FakeServer().use { source ->
            val session = connected(client, gui, source)
            session.dialogs.entries = listOf(
                ResourceLocation.of("test:broken") to 5,
                ResourceLocation.of("test:valid") to mapOf("type" to "minecraft:notice", "title" to "valid"),
            )
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            client.context.queue += {
                entered.countDown()
                release.await(60, SECONDS)
            }
            try {
                assertTrue(entered.await(10, SECONDS))
                val queued = client.context.queue.size
                val type = id(session, ProtocolStates.PLAY, "show_dialog")
                source.sendAll(listOf(1, 2).map { entry -> Frame(type, OutByteBuffer().apply { writeVarInt(entry) }.toArray()) })
                until("the dialog batch to wait for the renderer") { client.context.queue.size > queued }
                assertTrue(session.network.active)
                assertNull(session.error)
            } finally {
                release.countDown()
            }
            awaitScreen<DialogScreen>(gui)
            assertEquals(screen<DialogScreen>(gui)?.dialog?.title?.message, "valid")
            assertNull(session.error)
            assertNull(screen<DisconnectedScreen>(gui))
            source.ping(session, ProtocolStates.PLAY)
        }
    }

    fun `consecutive play screen notifications only wait for applicable frames`() = withClient(active = true) { client, gui ->
        FakeServer().use { source ->
            val session = connected(client, gui, source)
            session.world.loaded = true
            session.player.id = 42
            session.world.entities.add(session.player.id, null, session.player)
            session.registries.gameEvent.addItem(minecraft("gamemode_change"), 3)
            val state = ProtocolStates.PLAY
            val count = 128
            fun repeatPacket(name: String, write: OutByteBuffer.(Int) -> Unit) {
                val type = id(session, state, name)
                val packets = List(count) { index -> Frame(type, OutByteBuffer().apply { write(index) }.toArray()) }
                val start = client.context.renderStats.totalFrames
                source.sendAll(packets)
                source.ping(session, state)
                val frames = client.context.renderStats.totalFrames - start
                assertTrue(frames < count / 2, "$name used $frames frames for $count packets")
            }
            repeatPacket("change_difficulty") { writeVarInt(it % 4); writeBoolean(it % 2 != 0) }
            assertTrue(session.world.difficulty!!.locked)
            repeatPacket("game_rule_values") { writeVarInt(0) }
            repeatPacket("game_event") { writeByte(3); writeFloat((it % 2).toFloat()) }
            assertEquals(session.player.localGamemode, Gamemodes.CREATIVE)
            session.player.permissionLevel = 0
            repeatPacket("entity_event") { writeInt(42); writeByte(25) }
            assertEquals(session.player.permissionLevel, 1)
            source.send(id(session, state, "entity_event")) { writeInt(42); writeByte(26) }
            source.ping(session, state)
            assertEquals(session.player.permissionLevel, 2)
        }
    }

    fun `pack pushes update the pending question while the renderer is held`() = withClient { client, gui ->
        FakeServer().use { source ->
            val session = connected(client, gui, source)
            awaitPacks()
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            client.context.queue += {
                entered.countDown()
                release.await(60, SECONDS)
            }
            val ids = List(3) { UUID.randomUUID() }
            try {
                assertTrue(entered.await(10, SECONDS))
                source.sendAll(ids.mapIndexed { index, id -> packPush(session, id, required = index == ids.lastIndex) })
                source.ping(session, ProtocolStates.PLAY)
                val drained = CountDownLatch(1)
                PackService.run { drained.countDown() }
                assertTrue(drained.await(3, SECONDS), "the pack worker waited for the render thread")
                assertEquals(PackService.handler.prompt!!.requests.map { it.id }, ids)
                assertTrue(PackService.handler.prompt!!.required)
            } finally {
                release.countDown()
            }
            awaitScreen<ResourcePackScreen>(gui)
            assertSame(screen<ResourcePackScreen>(gui)!!.prompt, PackService.handler.prompt)
        }
    }

    fun `five thousand pack pushes queue one opening while the renderer is held`() = withClient { client, gui ->
        FakeServer().use { source ->
            val session = connected(client, gui, source)
            awaitPacks()
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            client.context.queue += {
                entered.countDown()
                release.await(60, SECONDS)
            }
            val ids = List(5_000) { UUID.randomUUID() }
            try {
                assertTrue(entered.await(10, SECONDS))
                val queued = client.context.queue.size
                source.sendAll(ids.mapIndexed { index, id -> packPush(session, id, required = index == ids.lastIndex) })
                source.ping(session, ProtocolStates.PLAY)
                val drained = CountDownLatch(1)
                PackService.run { drained.countDown() }
                assertTrue(drained.await(30, SECONDS), "the pack worker waited for the render thread")
                assertEquals(queued + 1, client.context.queue.size, "queued openings")
                val prompt = PackService.handler.prompt!!
                assertEquals(prompt.requests.map { it.id }, ids)
                assertTrue(prompt.required)
            } finally {
                release.countDown()
            }
            awaitScreen<ResourcePackScreen>(gui)
            assertSame(screen<ResourcePackScreen>(gui)!!.prompt, PackService.handler.prompt)
            assertEquals(5_000, screen<ResourcePackScreen>(gui)!!.prompt.requests.size)
        }
    }

    private fun packPush(session: PlaySession, pack: UUID, required: Boolean) =
        Frame(id(session, ProtocolStates.PLAY, "resource_pack_push"), OutByteBuffer().apply {
            writeUUID(pack)
            writeString("http://127.0.0.1/test.zip")
            writeString("")
            writeBoolean(required)
            writeBoolean(false)
        }.toArray())

    private fun id(session: PlaySession, state: ProtocolStates, name: String): Int =
        session.version.s2c[state, DefaultPackets.S2C[state]!![name]!!]

    private fun dialog(session: PlaySession, state: ProtocolStates, title: String) = Frame(
        id(session, state, "show_dialog"),
        OutByteBuffer().apply {
            if (state == ProtocolStates.PLAY) writeVarInt(0)
            writeNBT(mapOf("type" to "notice", "title" to title), compressed = false, named = false)
        }.toArray(),
    )

    private fun FakeServer.ping(session: PlaySession, state: ProtocolStates) {
        val payload = OutByteBuffer().apply { writeInt(42) }.toArray()
        send(id(session, state, "ping")) { writeBareByteArray(payload) }
        val reply = next(session)
        assertEquals(reply.id, session.version.c2s[state, DefaultPackets.C2S[state]!!["pong"]!!])
        assertEquals(reply.body, payload)
    }

    fun `a transfer keeps the spectator menu`() = withClient { client, gui ->
        val menu = client.context.spectatorMenu
        try {
            handoff(client, gui, ProtocolStates.PLAY) { source, destination, _ ->
                menu.hotbarKey(0, System.nanoTime() / 1_000_000, { SpectatorMenu.Category(emptyList(), SpectatorMenu.TELEPORT_PROMPT) }) {}
                source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
                source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
            }
            assertTrue(menu.open)
        } finally {
            menu.close()
        }
    }

    fun `a transfer loads while it connects, with the settings of the session it leaves`() = withClient { client, gui ->
        val loaded = AtomicInteger()
        val dropped = AtomicInteger()
        val preloads = ArrayList<SessionPreload>()
        client::preload.forceSet(JoinPreload { profiles, version ->
            val assets = {
                check(preloads.size == 1) { "The preload must be recorded before its assets load" }
                SessionAssetsManager(AssetsLoader.createIntegrated(profiles.resources, version).properties).apply { this += Counted(loaded, dropped) }
            }
            val preload = SessionPreload(profiles, version, { throw UnsupportedOperationException() }, assets, loadLanguage = { _, _ -> throw UnsupportedOperationException() })
            preloads += preload
            preload.start { it() }
        })
        handoff(client, gui, ProtocolStates.PLAY) { source, destination, first ->
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
            until("the preload") { loaded.get() == 1 }
            assertSame(preloads.single().profiles, first.profiles)
            assertSame(preloads.single().version, first.version)
            assertEquals(dropped.get(), 0)
        }
        until("the preload to end with its session") { dropped.get() == 1 }
        assertEquals(loaded.get(), 1)
    }

    fun `a transfer that can not load ahead ends on the disconnected screen`() = withClient { client, gui ->
        client::preload.forceSet(JoinPreload { _, _ -> throw IllegalStateException("no preload") })
        FakeServer().use { source ->
            FakeServer().use { destination ->
                connected(client, gui, source)
                source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
                awaitScreen<DisconnectedScreen>(gui)
                assertNull(client.session)
                assertNotEquals(client.state, ClientStates.CONNECTING)
            }
        }
    }

    /** Counts how often the assets of a preload are loaded and unloaded */
    private class Counted(private val loads: AtomicInteger, private val unloads: AtomicInteger) : MemoryAssetsManager() {
        override val loaded = false

        override fun load(latch: AbstractLatch?) {
            loads.incrementAndGet()
        }

        override fun unload() {
            unloads.incrementAndGet()
        }
    }

    /** A pack kept over a transfer can finish while the next connection still logs in, which has no packet for its status. */
    fun `pack statuses wait for the end of the login`() = withClient { _, _ ->
        FakeServer().use { source ->
            val session = live(source)
            session.network.state = ProtocolStates.LOGIN
            val id = UUID.randomUUID()
            try {
                PackService.run {
                    PackService.bind(session)
                    PackService.handler.push(id, "ftp://127.0.0.1/a.zip", "", false, null)
                }
                awaitPacks()
                val written = CountDownLatch(1)
                session.network.client!!.execute { written.countDown() }
                assertTrue(written.await(10, SECONDS))
                session.network.state = ProtocolStates.CONFIGURATION
                val status = source.next(session)
                assertEquals(status.id, CONFIGURATION_PACK_STATUS)
                assertEquals(status.body.toList(), OutByteBuffer().apply { writeUUID(id); writeVarInt(5) }.toArray().toList())
                session.network.state = ProtocolStates.PLAY
                PackService.push(session, id, "ftp://127.0.0.1/a.zip", "", false, null)
                assertEquals(source.next(session).id, PLAY_PACK_STATUS)
            } finally {
                PackService.leave(session, false)
                awaitPacks()
                session.terminate()
            }
        }
    }

    fun `a live request replies before the old connection closes and the next one waits for that`() = withClient { client, gui ->
        var closedFirst = false
        handoff(client, gui, ProtocolStates.PLAY, onCreate = { first -> closedFirst = !first.network.active }) { source, destination, _ ->
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(REQUEST[ProtocolStates.PLAY]!!) { writeString(key) }
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
            val reply = source.read()!!
            assertEquals(reply.id, RESPONSE[ProtocolStates.PLAY])
            assertEquals(reply.body, present(byteArrayOf(2)))
            assertNull(source.read(), "the old connection closes right after the reply")
        }
        assertTrue(closedFirst, "the old connection was closed before the next one was built")
    }

    fun `requests before both phase switches reply in the old phase, then acknowledge, and the next packet decodes in the new one`() {
        LibreBlockSIT.setup()
        FakeServer().use { source ->
            val session = live(source)
            session.network.state = ProtocolStates.CONFIGURATION
            source.send(STORE[ProtocolStates.CONFIGURATION]!!) { store(byteArrayOf(1)) }
            source.send(REQUEST[ProtocolStates.CONFIGURATION]!!) { writeString(key) }
            source.send(FINISH_CONFIGURATION)
            source.send(REQUEST[ProtocolStates.PLAY]!!) { writeString(key) }
            assertEquals(source.next(session).let { it.id to it.body.toList() }, RESPONSE[ProtocolStates.CONFIGURATION]!! to present(byteArrayOf(1)).toList())
            assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
            assertEquals(source.next(session).let { it.id to it.body.toList() }, RESPONSE[ProtocolStates.PLAY]!! to present(byteArrayOf(1)).toList())

            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(REQUEST[ProtocolStates.PLAY]!!) { writeString(key) }
            source.send(START_CONFIGURATION)
            source.send(REQUEST[ProtocolStates.CONFIGURATION]!!) { writeString(key) }
            assertEquals(source.next(session).let { it.id to it.body.toList() }, RESPONSE[ProtocolStates.PLAY]!! to present(byteArrayOf(2)).toList())
            assertEquals(source.next(session).id, CONFIGURATION_ACKNOWLEDGED)
            assertEquals(source.next(session).let { it.id to it.body.toList() }, RESPONSE[ProtocolStates.CONFIGURATION]!! to present(byteArrayOf(2)).toList())
            session.terminate()
        }
    }

    fun `the last chunk batch reply leaves in play before the reconfiguration acknowledgement and the estimate starts over after it`() {
        LibreBlockSIT.setup()
        FakeServer().use { source ->
            val session = live(source)
            session.network.state = ProtocolStates.CONFIGURATION
            source.send(FINISH_CONFIGURATION)
            assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)

            // Far more chunks than the time taken allows: the sample is clamped to a third of 2 ms, so 7 ms over 4/3 ms.
            source.send(CHUNK_BATCH_START)
            source.send(CHUNK_BATCH_FINISHED) { writeVarInt(100_000) }
            source.send(START_CONFIGURATION)
            assertEquals(source.next(session).let { it.id to it.body.toList() }, CHUNK_BATCH_RECEIVED to listOf<Byte>(0x40, 0xA8.toByte(), 0, 0))
            assertEquals(source.next(session).id, CONFIGURATION_ACKNOWLEDGED)

            source.send(FINISH_CONFIGURATION)
            assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
            source.send(CHUNK_BATCH_FINISHED) { writeVarInt(0) }
            assertEquals(source.next(session).let { it.id to it.body.toList() }, CHUNK_BATCH_RECEIVED to listOf<Byte>(0x40, 0x60, 0, 0))
            session.terminate()
        }
    }

    fun `resuming held packets while more arrive keeps them in order and replies in the right phase`() {
        LibreBlockSIT.setup()
        FakeServer().use { source ->
            val session = live(source)
            session.network.state = ProtocolStates.CONFIGURATION
            val receiver = session.network.client!!.receiver
            receiver.paused = true
            val count = 200
            // Packets arriving while held are decoded in the phase of their arrival, so the switch is sent once the held ones replied.
            val caughtUp = CountDownLatch(1)
            val sender = thread(name = "Fake server sender") {
                for (index in 1..count) {
                    if (index == count / 2) {
                        check(caughtUp.await(30, SECONDS))
                        source.send(FINISH_CONFIGURATION)
                    }
                    val state = if (index < count / 2) ProtocolStates.CONFIGURATION else ProtocolStates.PLAY
                    source.send(STORE[state]!!) { store(byteArrayOf(index.toByte())) }
                    source.send(REQUEST[state]!!) { writeString(key) }
                    if (index == count / 4) receiver.paused = false
                }
            }
            val replies = ArrayList<Pair<Int, List<Byte>>>()
            while (replies.size < count + 1) {
                replies += source.next(session).let { it.id to it.body.toList() }
                if (replies.size == count / 2 - 1) caughtUp.countDown()
            }
            sender.join(30_000)
            val expected = ArrayList<Pair<Int, List<Byte>>>()
            for (index in 1..count) {
                if (index == count / 2) expected += FINISH_ACKNOWLEDGED to emptyList()
                val state = if (index < count / 2) ProtocolStates.CONFIGURATION else ProtocolStates.PLAY
                expected += RESPONSE[state]!! to present(byteArrayOf(index.toByte())).toList()
            }
            assertEquals(replies, expected)
            session.terminate()
        }
    }

    fun `a login cookie request is answered at once while the game holds its tick lock`() {
        LibreBlockSIT.setup()
        FakeServer().use { source ->
            val session = live(source)
            session.network.state = ProtocolStates.LOGIN
            session.cookies[ResourceLocation.of(key)] = byteArrayOf(7)
            val held = CountDownLatch(1)
            val release = CountDownLatch(1)
            val ticks = thread(name = "Ticks") { session.ticker.exclusive { held.countDown(); release.await(30, SECONDS) } }
            try {
                assertTrue(held.await(30, SECONDS))
                source.send(LOGIN_REQUEST) { writeString(key) }
                val reply = source.next(session)
                assertEquals(reply.id, LOGIN_RESPONSE)
                assertEquals(reply.body, present(byteArrayOf(7)))
            } finally {
                release.countDown()
                ticks.join(30_000)
                session.terminate()
            }
        }
    }

    fun `a transfer is marked once its bundle closed and no listener took it`() {
        LibreBlockSIT.setup()
        FakeServer().use { source ->
            val session = live(source)
            session.network.state = ProtocolStates.PLAY
            val receiver = session.network.client!!.receiver
            val taken = AtomicInteger()
            receiver.listen(object : C2SPacketListener {
                override fun onReceive(packet: S2CPacket) = (packet is TransferS2CP && taken.getAndIncrement() == 0)
            })
            receiver.paused = true
            // Taken by a listener: never marked.
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
            source.send(BUNDLE_DELIMITER)
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(REQUEST[ProtocolStates.PLAY]!!) { writeString(key) }
            until("listener saw the first transfer") { taken.get() >= 1 }
            // Inside an open bundle: not yet.
            Thread.sleep(200)
            assertEquals(session.transfer, TransferStates.NONE)
            source.send(BUNDLE_DELIMITER)
            until("transfer marked when its bundle closed") { session.transfer == TransferStates.PENDING }
            session.terminate()
            assertEquals(session.transfer, TransferStates.CANCELLED)
        }
    }

    fun `resuming while the server still sends and hangs up hands off once with the earlier value`() = withClient { client, gui ->
        handoff(client, gui, ProtocolStates.PLAY) { source, destination, first ->
            val receiver = first.network.client!!.receiver
            receiver.paused = true
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
            val resume = thread(name = "Resume") { receiver.paused = false }
            repeat(20) { source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(3)) } }
            source.hangUp()
            resume.join(30_000)
        }
    }

    fun `a server write after the client closed the old connection on transfer is ignored`() = withClient { client, gui ->
        handoff(client, gui, ProtocolStates.PLAY) { source, destination, first ->
            source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(2)) }
            source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(destination.port) }
            until("old connection closed") { !first.network.active }
            Thread.sleep(100)
            repeat(64) { source.send(STORE[ProtocolStates.PLAY]!!) { store(byteArrayOf(3)) } }
            source.hangUp()
        }
    }

    fun `a kick before a waiting transfer ends the session without it`() = cancelled(reason = "Bye") { source, _, first ->
        source.send(KICK) { writeBareByteArray(nbtString("Bye")) }
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
        first.network.client!!.receiver.paused = false
        assertNull(source.read(), "the kick closes the connection")
    }

    fun `a timeout cancels a waiting transfer`() = cancelled(reason = "disconnect.timeout") { source, _, first ->
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
        first.network.client!!.handleError(ReadTimeoutException.INSTANCE)
        assertTrue(first.network.failure === ReadTimeoutException.INSTANCE)
    }

    fun `a decode error cancels a waiting transfer`() = cancelled { source, _, first ->
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        source.send(STORE[ProtocolStates.PLAY]!!) { writeString(key); writeVarInt(5121); writeBareByteArray(ByteArray(5121)) }
        until("transfer cancelled") { first.transfer == TransferStates.CANCELLED }
    }

    fun `leaving through disconnect cancels a waiting transfer`() = cancelled(leave = true) { source, client, first ->
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
        client.backToServerList()
    }

    fun `terminating the session cancels a waiting transfer`() = cancelled { source, _, first ->
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
        first.terminate()
    }

    fun `a server that hangs up without a reason shows the end of the stream`() = cancelled(reason = "disconnect.endOfStream", marked = false, held = false) { source, _, _ ->
        source.hangUp()
    }

    fun `a transfer in a bundle the server never closes is not marked and the hang up is a plain disconnect`() = cancelled(marked = false, held = false) { source, _, first ->
        source.send(BUNDLE_DELIMITER)
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        source.send(REQUEST[ProtocolStates.PLAY]!!) { writeString(key) }
        source.hangUp()
        until("old connection closed") { !first.network.active }
        assertNull(source.read(), "nothing of the open bundle ran")
    }

    fun `a rejected bundle with a transfer inside is a plain disconnect`() = cancelled(marked = false, held = false) { source, _, _ ->
        source.send(BUNDLE_DELIMITER)
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        source.send(START_CONFIGURATION)
        assertNull(source.read(), "the bundle is rejected and the connection closed")
    }

    fun `a rejected bundle cancels a transfer already waiting`() = cancelled { source, _, first ->
        source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
        until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
        source.send(BUNDLE_DELIMITER)
        source.send(START_CONFIGURATION)
        assertNull(source.read(), "the bundle is rejected and the connection closed")
    }

    fun `a transfer without a server entry that runs after the hang up fails as a packet error with a report`() = guard { it.server = null }

    fun `a transfer without a handler that runs after the hang up fails as a packet error with a report`() = guard { it.transferHandler = null }

    fun `a finished configuration is answered once the world is prepared, and what came behind it after that`() = preparing { client, _, source, session ->
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(7L) }
        source.send(PLAY_KEEP_ALIVE) { writeLong(8L) }
        Thread.sleep(300)
        assertEquals(source.pending, 0, "answered while the world was not prepared")
        assertEquals(session.network.state, ProtocolStates.CONFIGURATION)

        client.context.fence.end()
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        for (id in 7L..8L) assertKeptAlive(source.next(session), id)
        assertSame(client.context.preparing, session)
        assertNull(client.context.session, "drawn before the login")
        val timings = client.context.joinTimings!!

        session.state = PlaySessionStates.SPAWNING
        val marks = { Regex("(attach requested|prepared|login|attached) \\d+").findAll(timings.summary()).map { it.groupValues[1] }.toList() }
        until("the world is drawn") { client.context.session === session && "attached" in marks() }
        assertEquals(marks(), listOf("attach requested", "prepared", "login", "attached"))
    }

    fun `leaving between the prepared world and the login leaves nothing behind`() = preparing { client, _, source, session ->
        source.send(FINISH_CONFIGURATION)
        client.context.fence.end()
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        client.leavePlay()
        until("the world is gone") { client.context.preparing == null && client.context.session == null }
        client.context.fence.begin() // free again
        assertNull(session.worldPreparation)
    }

    fun `a kick while the world is prepared shows its reason once the server closes the connection`() = preparing { client, gui, source, session ->
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(7L) }
        source.send(KICK) { writeBareByteArray(nbtString("Bye")) }
        source.hangUp()
        // not after the preparation, which the test still holds
        until("the kick") { session.state == PlaySessionStates.KICKED }
        assertFalse(session.network.active)
        client.context.fence.end()
        assertReason(client, gui, "Bye")
    }

    fun `a kick while the world is prepared shows its reason once the server resets the connection`() = preparing { client, gui, source, session ->
        source.send(FINISH_CONFIGURATION)
        source.send(KICK) { writeBareByteArray(nbtString("Bye")) }
        until("the kick was read, a reset discards what was not") { waiting(session) == 1 }
        source.reset()
        until("the kick") { session.state == PlaySessionStates.KICKED }
        client.context.fence.end()
        assertReason(client, gui, "Bye")
        assertNull(session.error)
    }

    fun `a kick while the world is prepared shows its reason at the latest once it is`() = preparing { client, gui, source, session ->
        source.send(FINISH_CONFIGURATION)
        source.send(KICK) { writeBareByteArray(nbtString("Bye")) }
        until("the kick was read") { waiting(session) == 1 }
        assertTrue(session.network.active)
        client.context.fence.end()
        assertReason(client, gui, "Bye")
    }

    fun `a server that hangs up while the world is prepared is noticed at once`() = preparing { client, gui, source, session ->
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(7L) }
        source.hangUp()
        until("the connection ended") { !session.network.active }
        assertNull(session.error)
        client.context.fence.end()
        awaitState(client, ClientStates.DISCONNECTED)
        awaitScreen<DisconnectedScreen>(gui)
    }

    fun `a session kicked while its world is prepared is not kept by the disconnect screen`() = withClient { client, gui ->
        FakeServer().use { source ->
            val kicked = heldSession(client, gui, source) { session ->
                source.send(KICK) { writeBareByteArray(nbtString("Bye")) }
                source.hangUp()
                until("the kick") { session.state.disconnected }
            }
            assertReason(client, gui, "Bye")
            assertCollected(kicked, client.context, 8)
        }
    }

    /** The reason is a text of the client in the session's language, unlike a kick's own text. */
    fun `a session whose server went away is not kept by the disconnect screen`() = withClient { client, gui ->
        FakeServer().use { source ->
            val lost = lostSession(client, gui, source)
            awaitScreen<DisconnectedScreen>(gui)
            assertCollected(lost, client.context, 8)
        }
    }

    fun `a session left while its world is prepared is not kept until the wait would have ended`() = withClient { client, gui ->
        FakeServer().use { source ->
            val left = heldSession(client, gui, source) { Thread.sleep(300); client.context.fence.end(); client.leavePlay() }
            assertCollected(left, client.context, 8)
        }
    }

    fun `a finished configuration does not wait longer than its limit and is answered once`() = held(limit = 300L) { source, session, hold ->
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(7L) }
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        hold().release()
        assertKeptAlive(source.next(session), 7L)
        Thread.sleep(100)
        assertEquals(source.pending, 0)
    }

    /** The server counts the flying of a player from the confirmed position on: nothing is confirmed before the world can be drawn. */
    fun `what follows an answer at the limit waits for the prepared world`() = held(limit = 300L) { source, session, hold ->
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(1L) }
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        until("play") { session.network.state == ProtocolStates.PLAY } // switched right after the answer is written
        source.send(PLAY_KEEP_ALIVE) { writeLong(2L) }
        Thread.sleep(500)
        assertEquals(source.pending, 0)
        hold().release()
        for (id in 1L..2L) assertKeptAlive(source.next(session), id)
    }

    fun `what follows an answer at the limit is read before the server gives the client up`() = held(limit = 200L, playLimit = 3_000L) { source, session, _ ->
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(1L) }
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        assertEquals(source.pending, 0)
        assertKeptAlive(source.next(session), 1L)
    }

    /** It placed the player at the login already, and the versions up to 1.16.5 drop a client after 15 s of silence. */
    fun `a server without a configuration phase does not wait longer than the first limit`() = held(limit = 200L, playLimit = 60_000L, protocol = 763) { source, session, _ ->
        val start = System.nanoTime()
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(1L) }
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        assertKeptAlive(source.next(session), 1L)
        assertTrue(System.nanoTime() - start < SECONDS.toNanos(10), "answered late")
    }

    fun `a finished configuration is answered early when too much waits behind it`() = held(capacity = 100_000L) { source, session, _ ->
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(0L) }
        Thread.sleep(200)
        assertEquals(source.pending, 0)
        for (id in 1L..20_000L) source.send(PLAY_KEEP_ALIVE) { writeLong(id) }
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        for (id in 0L..20_000L) assertKeptAlive(source.next(session), id)
    }

    fun `compressed packets behind a finished configuration are read in order`() = held { source, session, hold ->
        // As in the game on the receiving thread: from another one the first frames may pass before the handlers are in place.
        val ready = CountDownLatch(1)
        session.network.client!!.execute { session.network.client!!.setupCompression(64); ready.countDown() }
        assertTrue(ready.await(30, SECONDS))
        source.compressed = true
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(1L) }
        source.send(STORE[ProtocolStates.PLAY]!!) { store(ByteArray(2000) { 5 }) }
        source.send(PLAY_KEEP_ALIVE) { writeLong(2L) }
        Thread.sleep(200)
        assertEquals(source.pending, 0)
        hold().release()
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        for (id in 1L..2L) assertKeptAlive(source.next(session), id)
        until("the cookie") { session.cookies[ResourceLocation.of(key)]?.size == 2000 }
    }

    /** As for a server without a configuration phase: the translation keeps its first packets until the answer passes, and hands them on while it is written. */
    fun `packets the translation hands on while the answer is written are read after it and before the waiting ones`() = held { source, session, hold ->
        channel(session).pipeline().addBefore(PacketDecoder.NAME, "translation", object : ChannelOutboundHandlerAdapter() {
            private var kept = true

            override fun write(context: ChannelHandlerContext, message: Any, promise: ChannelPromise) {
                if (kept) {
                    kept = false
                    val frame = OutByteBuffer().apply { writeVarInt(PLAY_KEEP_ALIVE); writeLong(1L) }.toArray()
                    context.fireChannelRead(ArbitraryByteArray(0, frame.size, frame))
                }
                context.write(message, promise)
            }
        })
        source.send(FINISH_CONFIGURATION)
        source.send(PLAY_KEEP_ALIVE) { writeLong(2L) }
        Thread.sleep(200)
        hold().release()
        assertEquals(source.next(session).id, FINISH_ACKNOWLEDGED)
        for (id in 1L..2L) assertKeptAlive(source.next(session), id)
    }

    private fun channel(session: PlaySession) = NettyClient::class.java.getDeclaredField("channel").apply { isAccessible = true }.get(session.network.client) as Channel

    /** The frames that wait behind the finished configuration of [session]. */
    private fun waiting(session: PlaySession): Int {
        val hold = channel(session).pipeline()[ConfigurationHold.RECEIVED] ?: return 0
        return (hold.javaClass.superclass.getDeclaredField("frames").apply { isAccessible = true }.get(hold) as Collection<*>).size
    }

    /** A session without a client that waits behind its finished configuration as given, until the test releases it. */
    private fun held(limit: Long = 30_000L, capacity: Long = 1_000_000L, playLimit: Long = 30_000L, protocol: Int = ProtocolDefinition.PROTOCOL_VERSION, test: (FakeServer, PlaySession, () -> ConfigurationHold) -> Unit) {
        LibreBlockSIT.setup()
        FakeServer().use { source ->
            val session = live(source)
            session.network.state = ProtocolStates.CONFIGURATION
            session.network::serverProtocol.forceSet(protocol)
            val hold = CompletableFuture<ConfigurationHold>()
            session.worldPreparation = { hold.complete(session.network.client!!.hold(limit, capacity, playLimit, it)!!) }
            try {
                test(source, session) { hold.get(30, SECONDS) }
            } finally {
                session.terminate()
            }
        }
    }

    /** Runs [end] on a session of [client] that waits behind its finished configuration; the caller's frame never holds the session. */
    private fun heldSession(client: Client, gui: GUIRenderer, source: FakeServer, end: (PlaySession) -> Unit): WeakReference<PlaySession> {
        val session = connected(client, gui, source, ProtocolStates.CONFIGURATION)
        session.finishable()
        client.context.fence.begin()
        try {
            source.send(FINISH_CONFIGURATION)
            until("the world is prepared") { client.context.joinTimings?.summary()?.contains("attach requested") == true }
            end(session)
        } finally {
            client.context.fence.end()
        }
        return WeakReference(session)
    }

    /** Plays on a session of [client] until its server is gone; the caller's frame never holds the session. */
    private fun lostSession(client: Client, gui: GUIRenderer, source: FakeServer): WeakReference<PlaySession> {
        val session = connected(client, gui, source)
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(client.context, 2)
        source.hangUp()
        awaitState(client, ClientStates.DISCONNECTED)
        return WeakReference(session)
    }

    private fun assertCollected(session: WeakReference<PlaySession>, context: RenderContext, seconds: Int) {
        val timeout = TimeSource.Monotonic.markNow() + seconds.seconds
        awaitFrames(context, 2)
        while (session.get() != null && !timeout.hasPassedNow()) {
            System.gc()
            Thread.sleep(50)
        }
        assertNull(session.get())
    }

    private fun assertReason(client: Client, gui: GUIRenderer, reason: String) {
        awaitState(client, ClientStates.DISCONNECTED)
        awaitScreen<DisconnectedScreen>(gui)
        assertEquals(screen<DisconnectedScreen>(gui)!!.reasonText.message, reason)
        until("the world is gone") { client.context.preparing == null }
    }

    private fun assertKeptAlive(frame: Frame, id: Long) {
        assertEquals(frame.id to frame.body.toList(), KEEP_ALIVE_REPLY to OutByteBuffer().apply { writeLong(id) }.toArray().toList())
    }

    /** A session of a client in its first configuration; the preparation of its world waits until the test ends the fence. */
    private fun preparing(test: (Client, GUIRenderer, FakeServer, PlaySession) -> Unit) = withClient { client, gui ->
        FakeServer().use { source ->
            val session = connected(client, gui, source, ProtocolStates.CONFIGURATION)
            session.finishable()
            client.context.fence.begin()
            try {
                test(client, gui, source, session)
            } finally {
                client.context.fence.end()
                client.leavePlay()
            }
        }
    }

    /** A marked transfer whose guard fails after the server hung up: one disconnect, decided with the error, never a plain one. */
    private fun guard(breakIt: (PlaySession) -> Unit) = withClient { client, gui ->
        FakeServer().use { source ->
            val first = connected(client, gui, source)
            first.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")))
            breakIt(first)
            val replacements = replacements()
            try {
                val receiver = first.network.client!!.receiver
                receiver.paused = true
                source.send(TRANSFER[ProtocolStates.PLAY]!!) { transfer(1) }
                source.hangUp()
                until("transfer marked on arrival") { first.transfer == TransferStates.PENDING }
                until("old connection closed") { !first.network.active }
                awaitFrames(client.context, 2)
                assertEquals(client.state, ClientStates.CONNECTING, "the hang up waits for the transfer")
                receiver.paused = false
                awaitState(client, ClientStates.DISCONNECTED)
                awaitScreen<DisconnectedScreen>(gui)
                awaitFrames(client.context, 2)
                val disconnected = screen<DisconnectedScreen>(gui)!!
                assertEquals(disconnected.reasonText.message, ScreenText.tr(client.context, "disconnect.packetError").message)
                assertNotNull(disconnected.openReports, "a disconnect report was written")
                assertEquals(first.transfer, TransferStates.CANCELLED)
                assertNull(first.cookies[ResourceLocation.of(key)])
                assertEquals(replacements.get(), 0)
            } finally {
                GlobalEventMaster.unregister(replacements.listener)
                client.leavePlay()
            }
        }
    }

    /** Something ends the session while a transfer waits: the cookies go, no next connection starts and the client disconnects normally. */
    private fun cancelled(reason: String? = null, leave: Boolean = false, marked: Boolean = true, held: Boolean = true, end: (FakeServer, Client, PlaySession) -> Unit) = withClient { client, gui ->
        FakeServer().use { source ->
            val first = connected(client, gui, source)
            val replacements = replacements()
            try {
                if (held) first.network.client!!.receiver.paused = true
                end(source, client, first)
                if (leave) {
                    awaitState(client, ClientStates.TITLE)
                } else {
                    awaitState(client, ClientStates.DISCONNECTED)
                    awaitScreen<DisconnectedScreen>(gui)
                }
                // Whatever was still held runs now, and must not transfer.
                first.network.client!!.receiver.paused = false
                awaitFrames(client.context, 4)
                if (!leave && reason != null) {
                    val text = if (reason.startsWith("disconnect.")) ScreenText.tr(client.context, reason).message else reason
                    assertEquals(screen<DisconnectedScreen>(gui)!!.reasonText.message, text)
                }
                assertEquals(first.transfer, TransferStates.CANCELLED)
                assertFalse(first.transferring)
                // A waiting transfer drops the cookies it would have carried; without one nothing ever carries them.
                if (marked) assertNull(first.cookies[ResourceLocation.of(key)], "the cookies are discarded")
                assertEquals(replacements.get(), 0, "no next connection")
            } finally {
                GlobalEventMaster.unregister(replacements.listener)
                client.leavePlay()
            }
        }
    }

    /**
     * Connects to a source server with the cookie `01` and an active pack, runs [server], then lets the destination server ask for the cookie at login.
     * The destination is asked for its [protocol] first.
     * The next connection is held while it is checked; [kept] is whether the pack survived the transfer.
     */
    private fun handoff(client: Client, gui: GUIRenderer, state: ProtocolStates, kept: Boolean = true, protocol: Int = 778, onCreate: (PlaySession) -> Unit = {}, server: (FakeServer, FakeServer, PlaySession) -> Unit) {
        val pack = testPack(Files.createTempDirectory("transfer-handoff"))
        // The pack's status replies are not what these tests read.
        FakeServer(skip = setOf(PLAY_PACK_STATUS, CONFIGURATION_PACK_STATUS)).use { source ->
            FakeServer().use { destination ->
                val first = connected(client, gui, source, state)
                activatePack(pack)
                val created = CompletableFuture<PlaySession>()
                val packs = CompletableFuture<ActivationState?>()
                val release = CountDownLatch(1)
                val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
                    val next = event.session
                    if ((next.connection as? NetworkConnection)?.transfer != true) return@listen
                    onCreate(first)
                    // The starter fails at once once released; this test logs in by hand meanwhile.
                    next.established = true
                    PackService.run { packs.complete(PackService.manager.entries.singleOrNull()?.activation) }
                    created.complete(next)
                    check(release.await(30, SECONDS))
                }
                try {
                    server(source, destination, first)
                    destination.answerPing(protocol)
                    val next = created.get(30, SECONDS)
                    assertEquals(next.connection.serverProtocol, protocol)
                    assertEquals(first.transfer, TransferStates.HANDED_OFF)
                    if (kept) {
                        assertEquals(packs.get(30, SECONDS), ActivationState.ACTIVE)
                    } else {
                        assertNotEquals(packs.get(30, SECONDS), ActivationState.ACTIVE)
                        until("server packs cleared") { awaitPacks(); PackService.manager.entries.isEmpty() }
                    }

                    // The next connection logs in as a transfer and answers the login cookie request at once.
                    next::player.forceSet(first.player)
                    next.network.connect(next)
                    destination.accept()
                    val handshake = destination.read()!!
                    assertEquals(handshake.id, 0)
                    assertEquals(handshake.body.last().toInt(), 3, "intent transfer")
                    assertEquals(destination.read()!!.id, 0)
                    destination.send(LOGIN_REQUEST) { writeString(key) }
                    val reply = destination.read()!!
                    assertEquals(reply.id, LOGIN_RESPONSE)
                    assertEquals(reply.body, present(byteArrayOf(2)))
                } finally {
                    release.countDown()
                    GlobalEventMaster.unregister(listener)
                    client.leavePlay()
                    PackService.run { PackService.handler.leave(false) }
                    awaitPacks()
                    pack.toFile().deleteRecursively()
                }
            }
        }
    }

    /** A session of [client] on a real connection to [source], in [state], with the cookie `01`. */
    private fun connected(client: Client, gui: GUIRenderer, source: FakeServer, state: ProtocolStates = ProtocolStates.PLAY): PlaySession {
        val first = createPlaySession()
        VERSION.set(first, Versions["26.4"]!!)
        first::util.forceSet(SessionUtil(first))
        first.server = ServerData("First", "127.0.0.1:${source.port}")
        first::connection.forceSet(NetworkConnection(ServerAddress("127.0.0.1", source.port), native = false))
        first.cookies[ResourceLocation.of(key)] = byteArrayOf(1)
        client.connect(first, starter = {})
        first.network.connect(first)
        source.accept()
        until("connected") { first.network.state != null }
        first.network.state = state
        awaitScreen<ConnectScreen>(gui)
        return first
    }

    /** Gives a session what finishing a 26.4 configuration requires. */
    private fun PlaySession.finishable() {
        this::registries.forceSet(Registries(version = CreativeTestUtil.VERSION).apply { parent = CreativeTestUtil.vanilla })
        // What a server sends during configuration: every entry of the core pack, and the tags those and the client need, without members.
        configuration = SyncedRegistryCollector().apply {
            packs = KnownPackRepository.BUILT_IN.select(listOf(KnownPack("minecraft", "core", "26.4")))
            for (id in SyncedRegistries.IDS) addEntries(id, CorePackTable.entries(id.path).keys.map { minecraft(it) to null })
            addTags((CORE_TAGS.keys + SyncedRegistries.REQUIRED_TAGS.keys).associateWith { registry ->
                ((CORE_TAGS[registry] ?: emptyList()) + (SyncedRegistries.REQUIRED_TAGS[registry] ?: emptyList())).associateWith { IntArray(0) }
            })
        }
    }

    /** A test session on a real connection to [source], without a client, holding what finishing a 26.4 configuration requires. */
    private fun live(source: FakeServer): PlaySession {
        val session = createSession()
        VERSION.set(session, Versions["26.4"]!!)
        session::util.forceSet(SessionUtil(session))
        session.finishable()
        session::connection.forceSet(NetworkConnection(ServerAddress("127.0.0.1", source.port), native = false))
        session.network.connect(session)
        source.accept()
        until("connected") { session.network.state != null }
        return session
    }

    private class Replacements(val listener: EventListener, private val count: AtomicInteger) {
        fun get() = count.get()
    }

    private fun replacements(): Replacements {
        val count = AtomicInteger()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            if ((event.session.connection as? NetworkConnection)?.transfer == true) count.incrementAndGet()
        }
        return Replacements(listener, count)
    }

    private fun OutByteBuffer.store(payload: ByteArray) {
        writeString(key)
        writeVarInt(payload.size)
        writeBareByteArray(payload)
    }

    private fun OutByteBuffer.transfer(port: Int) {
        writeString("127.0.0.1")
        writeVarInt(port)
        writeVarInt(0)
    }

    /** The body of a cookie response holding [payload]. */
    private fun present(payload: ByteArray) = OutByteBuffer().apply {
        writeString(key)
        writeBoolean(true)
        writeVarInt(payload.size)
        writeBareByteArray(payload)
    }.toArray()

    /** A nameless network NBT string tag. */
    private fun nbtString(text: String): ByteArray {
        val bytes = text.toByteArray()
        return byteArrayOf(8, (bytes.size shr 8).toByte(), bytes.size.toByte()) + bytes
    }

    private data class Frame(val id: Int, val body: ByteArray)

    /** One connection of a server speaking uncompressed, unencrypted frames. */
    private class FakeServer(private val skip: Set<Int> = emptySet()) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).apply { soTimeout = 30_000 }
        val port get() = socket.localPort

        /** Whether frames are compressed from 64 bytes on, in both directions. */
        var compressed = false
        private var connection: Socket? = null
        private lateinit var input: DataInputStream
        private var peerClosed = false

        fun accept() {
            val connection = socket.accept()
            connection.soTimeout = 30_000
            connection.tcpNoDelay = true
            input = DataInputStream(connection.getInputStream())
            this.connection = connection
            peerClosed = false
        }

        fun send(id: Int, body: OutByteBuffer.() -> Unit = {}) {
            sendAll(listOf(Frame(id, OutByteBuffer().apply(body).toArray())))
        }

        fun sendAll(frames: List<Frame>) {
            val bytes = OutByteBuffer().apply {
                for ((id, body) in frames) {
                    val packet = OutByteBuffer().apply { writeVarInt(id); writeBareByteArray(body) }.toArray()
                    val data = if (compressed) compress(packet) else packet
                    writeVarInt(data.size)
                    writeBareByteArray(data)
                }
            }.toArray()
            synchronized(this) {
                if (peerClosed) return
                try {
                    val output = connection!!.getOutputStream()
                    output.write(bytes)
                    output.flush()
                } catch (_: IOException) {
                    // A transfer or a kick lets the client close the old connection first; a real server drops writes after that.
                    peerClosed = true
                }
            }
        }

        private fun compress(packet: ByteArray) = OutByteBuffer().apply {
            val large = packet.size >= 64
            writeVarInt(if (large) packet.size else 0)
            writeBareByteArray(if (large) ByteArrayOutputStream().also { out -> DeflaterOutputStream(out).use { it.write(packet) } }.toByteArray() else packet)
        }.toArray()

        /** Answers the ping that asks for the protocol. */
        fun answerPing(protocol: Int) {
            accept()
            assertEquals(read()!!.body.last().toInt(), 1, "intent status")
            assertEquals(read()!!.id, 0)
            send(0) { writeString("""{"version":{"name":"Test","protocol":$protocol},"players":{"max":20,"online":0},"description":"Test"}""") }
            connection!!.close()
        }

        /** The next frame not to be skipped, null once the client closed the connection. */
        fun read(): Frame? {
            while (true) {
                val length = input.varInt() ?: return null
                val data = ByteArray(length)
                input.readFully(data)
                val stream = data.inputStream()
                if (compressed) assertEquals(stream.varInt(), 0, "a small frame")
                val id = stream.varInt()!!
                if (id !in skip) return Frame(id, stream.readAllBytes())
            }
        }

        /** The bytes the client sent that were not read yet. */
        val pending get() = connection!!.getInputStream().available()

        /** The next frame of a connection that must stay open. */
        fun next(session: PlaySession) = read() ?: throw AssertionError("The client closed the connection", session.error)

        /** Ends the stream like a server that hangs up: the client reads to its end, nothing is reset. */
        fun hangUp() {
            synchronized(this) {
                if (peerClosed) return
                try {
                    connection!!.shutdownOutput()
                } catch (_: IOException) {
                    peerClosed = true
                }
            }
        }

        /** Ends the connection like a server that is killed: the client's reads fail. */
        fun reset() {
            connection!!.setSoLinger(true, 0)
            connection!!.close()
        }

        override fun close() {
            connection?.close()
            socket.close()
        }

        private fun InputStream.varInt(): Int? {
            var value = 0
            var shift = 0
            while (true) {
                val byte = read()
                if (byte < 0) return null
                value = value or ((byte and 0x7F) shl shift)
                if (byte and 0x80 == 0) return value
                shift += 7
            }
        }
    }

    private val PlaySession.network get() = connection as NetworkConnection

    private fun withClient(active: Boolean = false, test: (Client, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles(), accountRefresh = AccountRefresh())
        val other: OtherProfile? = OtherProfileManager.selected // unset without a boot
        OtherProfileManager.selected = client.profiles.other
        val previous = CLI.session
        val world = QuickPlayLog.world
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            if (active) client.asActive { test(client, gui) } else test(client, gui)
        } finally {
            if (client.state != ClientStates.QUITTING) client.stop()
            CLI.session = previous
            QuickPlayLog.world = world
            if (other != null) OtherProfileManager.selected = other
        }
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    private fun awaitPacks() {
        val drained = CountDownLatch(1)
        PackService.run { drained.countDown() }
        assertTrue(drained.await(30, SECONDS))
    }

    private fun testPack(folder: Path): Path {
        Files.writeString(folder.resolve("pack.mcmeta"), """{"pack":{"description":"Test","min_format":104,"max_format":104}}""")
        return folder
    }

    private fun activatePack(pack: Path) {
        PackService.run {
            PackService.manager.allow()
            PackService.manager.pushLocal(UUID.randomUUID(), pack)
            PackService.manager.update()
        }
        awaitPacks()
        assertEquals(PackService.manager.entries.single().activation, ActivationState.ACTIVE)
    }

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun until(what: String, condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val queued = SimpleLatch(1)
        context.queue += { queued.dec() }
        queued.await(30.seconds)
        val start = context.renderStats.totalFrames
        until("$frames frames") { context.renderStats.totalFrames >= start + frames }
    }

    private inline fun <reified T> awaitScreen(guiRenderer: GUIRenderer) = until(T::class.simpleName!!) { screen<T>(guiRenderer) != null }

    private fun awaitState(client: Client, state: ClientStates) = until("client state $state") { client.state == state }

    private companion object {
        val VERSION = PlaySession::version.field

        /** The tags the entries of the core pack reference. */
        val CORE_TAGS: Map<ResourceLocation, List<ResourceLocation>> by lazy {
            val enchantable = listOf(
                "armor", "bow", "chest_armor", "crossbow", "durability", "equippable", "fire_aspect", "fishing", "foot_armor", "head_armor", "leg_armor",
                "lunge", "mace", "melee_weapon", "mining", "mining_loot", "sharp_weapon", "sweeping", "trident", "vanishing", "weapon",
            )
            mapOf(
                "block" to listOf("infiniburn_overworld", "infiniburn_nether", "infiniburn_end", "blocks_wind_charge_explosions", "lightning_rods", "soul_speed_blocks"),
                "timeline" to listOf("in_overworld", "in_nether", "in_end"),
                "item" to enchantable.map { "enchantable/$it" } + CorePackTable.entries("sulfur_cube_archetype").keys.map { "sulfur_cube_archetype/$it" },
                "entity_type" to listOf("arrows", "sensitive_to_bane_of_arthropods", "sensitive_to_impaling", "sensitive_to_smite"),
                "enchantment" to listOf("armor", "boots", "bow", "crossbow", "damage", "mining", "riptide").map { "exclusive_set/$it" },
                "damage_type" to listOf("burn_from_stepping", "bypasses_invulnerability", "is_explosion", "is_fall", "is_fire", "is_projectile"),
                "dialog" to listOf("pause_screen_additions", "quick_actions"),
            ).entries.associate { (registry, names) -> minecraft(registry) to names.map { minecraft(it) } }
        }

        val REQUEST = mapOf(ProtocolStates.CONFIGURATION to 0, ProtocolStates.PLAY to 22)
        val STORE = mapOf(ProtocolStates.CONFIGURATION to 11, ProtocolStates.PLAY to 123)
        val TRANSFER = mapOf(ProtocolStates.CONFIGURATION to 12, ProtocolStates.PLAY to 133)
        val RESPONSE = mapOf(ProtocolStates.CONFIGURATION to 1, ProtocolStates.PLAY to 21)
        const val LOGIN_REQUEST = 5
        const val LOGIN_RESPONSE = 4
        const val FINISH_CONFIGURATION = 3
        const val FINISH_ACKNOWLEDGED = 3
        const val PLAY_KEEP_ALIVE = 46
        const val KEEP_ALIVE_REPLY = 28
        const val BUNDLE_DELIMITER = 0
        const val KICK = 33
        const val START_CONFIGURATION = 121
        const val CONFIGURATION_ACKNOWLEDGED = 16
        const val CHUNK_BATCH_FINISHED = 12
        const val CHUNK_BATCH_START = 13
        const val CHUNK_BATCH_RECEIVED = 11
        const val PLAY_PACK_STATUS = 50
        const val CONFIGURATION_PACK_STATUS = 6
    }
}
