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

package org.libreblock.protocol.via

import com.viaversion.nbt.tag.CompoundTag
import com.viaversion.nbt.tag.ListTag
import com.viaversion.nbt.tag.StringTag
import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.data.entity.EntityTracker
import com.viaversion.viaversion.api.minecraft.item.DataItem
import com.viaversion.viaversion.api.protocol.packet.Direction
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.api.type.Types
import com.viaversion.viaversion.protocols.v1_11_1to1_12.Protocol1_11_1To1_12
import com.viaversion.viaversion.protocols.v1_16_1to1_16_2.packet.ClientboundPackets1_16_2
import com.viaversion.viaversion.protocols.v1_19_3to1_19_4.packet.ClientboundPackets1_19_4
import com.viaversion.viaversion.protocols.v1_20to1_20_2.Protocol1_20To1_20_2
import com.viaversion.viaversion.protocols.v1_8to1_9.packet.ClientboundPackets1_8
import com.viaversion.viaversion.protocols.v1_9_1to1_9_3.packet.ClientboundPackets1_9_3
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.ToldResult
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CartographyMenu
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.container.types.MerchantMenu
import org.libreblock.data.container.types.StonecutterMenu
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.packet.receiver.QueuedS2CP
import org.libreblock.protocol.network.network.client.netty.pipeline.ClientPacketHandler
import org.libreblock.protocol.network.network.client.netty.pipeline.ConfigurationHold
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.network.network.client.netty.pipeline.length.LengthDecoder
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.common.PongC2SP
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.packets.s2c.common.PingS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemsS2CP
import org.libreblock.protocol.packets.s2c.play.container.SetCursorItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.SetPlayerInventoryS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.packets.s2c.play.world.VillagerTradesS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/** Clicks and recipes on their whole way between this client and a server before 1.17. */
@Test(groups = ["container", "network"])
class OldServerContainersTest {
    private val release by lazy { Versions["26.4"]!! }

    private class Pipe(val channel: EmbeddedChannel, val user: UserConnection, val received: List<ByteArray>, val queued: List<QueuedS2CP<*>>)

    private fun ByteArray.message() = ArbitraryByteArray(0, size, this)

    /** The client's network pipeline behind the join; with [client] its own decoder and handler read what arrives. */
    private fun pipe(protocol: Int, client: NettyClient? = null): Pipe {
        ViaTranslation.prepare(protocol)
        val received = ArrayList<ByteArray>()
        val queued = ArrayList<QueuedS2CP<*>>()
        val channel = EmbeddedChannel()
        if (client == null) {
            channel.pipeline().addLast(PacketDecoder.NAME, object : ChannelInboundHandlerAdapter() {
                override fun channelRead(context: ChannelHandlerContext, message: Any) {
                    if (message is QueuedS2CP<*>) {
                        queued += message
                        return
                    }
                    message as ArbitraryByteArray
                    received += message.array.copyOfRange(message.offset, message.offset + message.size)
                }
            })
        } else {
            channel.pipeline().addLast(PacketDecoder.NAME, PacketDecoder(client)).addLast(ClientPacketHandler.NAME, ClientPacketHandler(client.receiver))
        }
        channel.pipeline().addLast(PacketEncoder.NAME, ChannelOutboundHandlerAdapter())
        val user = ViaTranslation.inject(channel, protocol, client)
        val handshake = OutByteBuffer()
        handshake.writeVarInt(0)
        HandshakeC2SP("127.0.0.1", 25565, HandshakeC2SP.Actions.PLAY, release.protocolId).write(handshake)
        channel.writeOutbound(handshake.toArray().message())
        while (channel.readOutbound<Any>() != null) Unit
        user.protocolInfo.setState(State.PLAY)
        return Pipe(channel, user, received, queued)
    }

    private fun session(protocol: Int): PlaySession {
        val session = CreativeTestUtil.session()
        (session.connection as TestNetwork).serverProtocol = protocol
        return session
    }

    fun `the legacy rule confirmation stays translatable after protocol conversion`() {
        val pipe = pipe(47)
        try {
            IntegratedLanguage.load("en_us")
            val text = listOf(
                """{"translate":"commands.gamerule.success","color":"gray"}""" to "Game rule has been updated",
                """{"text":"commands.gamerule.success"}""" to "commands.gamerule.success",
            )
            val session = session(47)
            for ((raw, expected) in text) {
                val packet = OutByteBuffer().apply {
                    writeVarInt(2)
                    writeString(raw)
                    writeByte(1)
                }
                pipe.channel.writeInbound(packet.toArray().message())
                val converted = PlayInByteBuffer(pipe.received.last(), session)
                converted.readVarInt()
                val component = converted.readNbt(Int.MAX_VALUE, 512, false)
                assertEquals(ChatComponent.ofTree(component, IntegratedLanguage.LANGUAGE, null, restricted = true).message, expected, component.toString())
            }
            assertEquals(pipe.received.size, text.size)
        } finally {
            pipe.channel.finishAndReleaseAll()
        }
    }

    /** Slot, mode, item id and count of each click the client sent, as a server before 1.17 reads them; no item is null. The [actions] are what its answers name. */
    private fun PlaySession.clicks(pipe: Pipe, items: MutableList<ViaItem?> = ArrayList(), actions: MutableList<Int> = ArrayList()): List<List<Int?>> {
        val clicks = ArrayList<List<Int?>>()
        while (true) {
            val packet = (connection as TestNetwork).take() as? PlayC2SPacket ?: break
            if (packet !is ContainerClickC2SP) continue
            val buffer = PlayOutByteBuffer(this)
            buffer.writeVarInt(release.c2s[ProtocolStates.PLAY, DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]])
            packet.write(buffer)
            pipe.channel.writeAndFlush(buffer.toArray().message()).cause()?.let { throw it }
            val sent = pipe.channel.readOutbound<ArbitraryByteArray>()
            val read = Unpooled.wrappedBuffer(sent.array, sent.offset, sent.size)
            Types.VAR_INT.readPrimitive(read) // packet
            read.readByte() // container
            val slot = read.readShort().toInt()
            read.readByte() // button
            actions += read.readShort().toInt()
            val mode = Types.VAR_INT.readPrimitive(read)
            val item = itemTypes(connection.serverProtocol).first.read(read)
            clicks += listOf(slot, mode, item?.identifier(), item?.amount())
            items += item
            assertEquals(read.readableBytes(), 0)
        }
        return clicks
    }

    private fun PlaySession.crafting(planks: Int, vararg cells: Int = intArrayOf(1, 2, 4, 5)): Container {
        val menu = CraftingMenu(this, ContainerTestUtil.menuType("crafting"), null, 1)
        for (cell in cells) menu.setItem(cell, registries.stack("oak_planks").copy(count = planks))
        menu.setItem(0, registries.stack("crafting_table"))
        menu.setItem(10, registries.stack("oak_planks").copy(count = 7))
        return menu
    }

    private val planks = 15 // item id in 1.16.5, the second click's
    private val table = 183

    /** Measured on 1.12.2 and 1.16.5: with another item the server ignores the second click, and it tells nothing of the tables it takes itself. */
    fun `a shift-click for several results is followed by another click`() {
        val session = session(754)
        val menu = session.crafting(10)
        ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
        ContainerClicks.click(menu, 10, 0, Container.PICKUP)
        assertEquals(session.clicks(pipe(754)), listOf(listOf(0, 1, table, 1), listOf(10, 0, planks, 7)))
        assertEquals((0..9).mapNotNull { menu[it] }, emptyList<Any>())
        assertEquals(menu[45]!!.let { it.id to it.count }, "crafting_table" to 10)
        assertEquals(menu.floating!!.count, 7)
    }

    fun `a shift-click for a single result names nothing`() {
        val session = session(754)
        val menu = session.crafting(1)
        ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
        ContainerClicks.click(menu, 10, 0, Container.PICKUP)
        assertEquals(session.clicks(pipe(754)), listOf(listOf(0, 1, null, null), listOf(10, 0, planks, 7)))
    }

    fun `results stop when the inventory is full and the next one waits`() {
        val session = session(754)
        val menu = session.crafting(5)
        for (slot in 11..45) menu.setItem(slot, session.registries.stack("dirt").copy(count = 64))
        menu.setItem(20, session.registries.stack("crafting_table").copy(count = 62))
        ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
        assertEquals(session.clicks(pipe(754)), listOf(listOf(0, 1, table, 1)))
        assertEquals(menu[20]!!.count, 64)
        assertEquals(menu[0]!!.id, "crafting_table")
        assertEquals(menu[1]!!.count, 3)
    }

    /** The server crafts once more only for a real recipe: naming the planks that did not fit makes it ignore the second click. */
    fun `a result that fits only in part leaves nothing behind`() {
        val session = session(754)
        val menu = CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 1)
        menu.setItem(1, session.registries.stack("oak_log"))
        menu.setItem(0, session.registries.stack("oak_planks").copy(count = 4))
        for (slot in 10..45) menu.setItem(slot, session.registries.stack("dirt").copy(count = 64))
        menu.setItem(20, session.registries.stack("oak_planks").copy(count = 63))
        ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
        assertNull(menu[0])
        assertNull(menu[1])
        assertEquals(menu[20]!!.count, 64)
        ContainerClicks.click(menu, 20, 0, Container.PICKUP)
        assertEquals(session.clicks(pipe(754)), listOf(listOf(0, 1, null, null), listOf(20, 0, planks, 64)))
        assertEquals(menu.floating!!.count, 64)
    }

    private fun PlaySession.menu(vararg cells: Pair<Int, Pair<String, Int>>, result: Pair<String, Int>? = null): CraftingMenu {
        val menu = CraftingMenu(this, ContainerTestUtil.menuType("crafting"), null, 1)
        player.items.containers[1] = menu
        player.items.opened = menu
        for ((slot, item) in cells) menu.setItem(slot, registries.stack(item.first).copy(count = item.second))
        result?.let { menu.setItem(0, registries.stack(it.first).copy(count = it.second)) }
        return menu
    }

    private fun Container.show(slot: Int = 0) = this[slot]?.let { it.id to it.count }

    private fun PlaySession.actions(pipe: Pipe): List<Int> = ArrayList<Int>().also { clicks(pipe, actions = it) }

    /** The server's answer to the click [action], on the way through the translation. */
    private fun PlaySession.answer(pipe: Pipe, action: Int, container: Int = 1, accepted: Boolean = true) {
        val buffer = Unpooled.buffer()
        Types.VAR_INT.writePrimitive(buffer, sent(connection.serverProtocol, "CONTAINER_ACK"))
        buffer.writeByte(container)
        buffer.writeShort(action)
        buffer.writeBoolean(accepted)
        val before = pipe.queued.size
        pipe.channel.writeInbound(ByteBufUtil.getBytes(buffer).message())
        for (queued in pipe.queued.drop(before)) (queued.packet as PlayS2CPacket).handle(this)
    }

    /** Measured on 1.16.5: a click on the result of the grid before is refused, and the clicks behind it are lost. */
    fun `a result is gone while the grid does not make it`() {
        for (protocol in listOf(393, 754)) {
            val session = session(protocol)
            val menu = session.menu(
                1 to ("oak_planks" to 3), 2 to ("oak_planks" to 3), 4 to ("oak_planks" to 3), 5 to ("oak_planks" to 3), 38 to ("dirt" to 7),
                result = "crafting_table" to 1,
            )
            ContainerClicks.click(menu, 5, 0, Container.QUICK_MOVE)
            assertNull(menu[0])
            ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
            ContainerClicks.click(menu, 0, 0, Container.PICKUP)
            ContainerClicks.click(menu, 38, 0, Container.PICKUP)
            assertEquals(session.clicks(pipe(protocol)).map { it[0] to it[1] }, listOf(5 to 1, 38 to 0), "$protocol")
            assertEquals((1..5).map { menu.show(it)?.second }, listOf(3, 3, null, 3, null))
            assertEquals(menu.floating!!.count, 7)
        }
    }

    fun `a result is there again with the same grid`() {
        val session = session(754)
        val menu = session.menu(1 to ("oak_planks" to 3), 2 to ("oak_planks" to 3), 4 to ("oak_planks" to 3), 5 to ("oak_planks" to 3), result = "crafting_table" to 1)
        ContainerClicks.click(menu, 5, 0, Container.PICKUP)
        assertNull(menu[0])
        ContainerClicks.click(menu, 5, 0, Container.PICKUP)
        assertEquals(menu.show(), "crafting_table" to 1)
        ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
        assertEquals(session.clicks(pipe(754)).last(), listOf(0, 1, table, 1))
        assertEquals(menu.show(45), "crafting_table" to 3)
        assertEquals((0..9).mapNotNull { menu[it] }, emptyList<Any>())
    }

    fun `one more item in the grid hides the result as well`() {
        val session = session(754)
        val menu = session.menu(1 to ("oak_log" to 3), 38 to ("dirt" to 7), result = "oak_planks" to 4)
        ContainerClicks.click(menu, 38, 0, Container.PICKUP)
        assertEquals(menu.show(), "oak_planks" to 4)
        ContainerClicks.click(menu, 2, 1, Container.PICKUP)
        assertNull(menu[0])
    }

    /** Measured on 1.16.5 with 0 and 300 ms: both clicks have to name the four planks. */
    fun `results are taken by clicks in a row`() {
        for (protocol in listOf(393, 754)) {
            val session = session(protocol)
            val menu = session.menu(1 to ("oak_log" to 2), 38 to ("dirt" to 7), result = "oak_planks" to 4)
            repeat(3) { ContainerClicks.click(menu, 0, 0, Container.PICKUP) }
            ContainerClicks.click(menu, 40, 0, Container.PICKUP)
            ContainerClicks.click(menu, 38, 0, Container.PICKUP)
            val clicks = session.clicks(pipe(protocol))
            assertEquals(clicks.map { it[0] to it[3] }, listOf(0 to 4, 0 to 4, 40 to null, 38 to 7), "$protocol")
            assertEquals(clicks[0], clicks[1])
            assertEquals(menu.show(40), "oak_planks" to 8)
            assertNull(menu[0])
            assertNull(menu[1])
        }
    }

    /** Measured on 1.8.9, 1.12.2 and 1.16.5: a key takes one result, and so does dropping the whole stack. */
    fun `keys take one result each`() {
        val session = session(754)
        val menu = session.menu(1 to ("oak_log" to 4), result = "oak_planks" to 4)
        ContainerClicks.click(menu, 0, 4, Container.SWAP)
        ContainerClicks.click(menu, 0, 6, Container.SWAP)
        assertEquals(listOf(41, 43).map { menu.show(it) }, List(2) { "oak_planks" to 4 })
        ContainerClicks.click(menu, 0, 1, Container.THROW)
        assertEquals(menu.show(1), "oak_log" to 1)
        assertEquals(menu.show(), "oak_planks" to 4)
        ContainerClicks.click(menu, 0, 1, Container.THROW)
        assertNull(menu[0])
        ContainerClicks.click(menu, 0, 1, Container.THROW)
        assertEquals(session.clicks(pipe(754)).size, 4)
    }

    fun `cuts are taken by clicks in a row`() {
        val session = session(754)
        val menu = StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 1)
        menu.setItem(0, session.registries.stack("stone").copy(count = 3))
        menu.setItem(1, session.registries.stack("stone_bricks"))
        repeat(2) { ContainerClicks.click(menu, 1, 0, Container.PICKUP) }
        assertEquals(session.clicks(pipe(754)).map { it[3] }, listOf(1, 1))
        assertEquals(menu.floating!!.count, 2)
        assertEquals(menu.show(0), "stone" to 1)
    }

    /** With 300 ms the results of the single steps come while the grid is already further. */
    fun `results of an older grid are not shown`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 8))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        for (cell in listOf(1, 2, 4, 5)) ContainerClicks.click(menu, cell, 1, Container.PICKUP)
        val actions = session.actions(pipe)
        assertEquals(actions.toSet().size, 5)
        session.answer(pipe, actions[0])
        for ((index, told) in listOf("oak_button", "oak_pressure_plate", null).withIndex()) {
            menu.setItem(0, told?.let { session.registries.stack(it) })
            assertNull(menu[0], "$told")
            session.answer(pipe, actions[index + 1])
            assertNull(menu[0], "$told")
        }
        menu.setItem(0, session.registries.stack("crafting_table"))
        assertNull(menu[0])
        session.answer(pipe, actions[4])
        assertEquals(menu.show(), "crafting_table" to 1)
    }

    /** The server ignores what was sent before this client acknowledges the refusal, so no answers to that come. */
    fun `a refusal is acknowledged and its contents show the result at once`() {
        for (protocol in listOf(47, 316, 340, 754)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val menu = session.menu(1 to ("oak_log" to 2), result = "oak_planks" to 4)
            repeat(3) { ContainerClicks.click(menu, 0, 0, Container.PICKUP) }
            val action = session.actions(pipe).first()
            val received = pipe.received.size
            session.answer(pipe, action, accepted = false)
            val ping = PlayInByteBuffer(pipe.received[received], session)
            assertEquals(release.s2c[ProtocolStates.PLAY, ping.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!!["ping"])
            assertEquals(ping.readInt(), (1 shl 30) or (1 shl 16) or action)
            PingS2CP(PlayInByteBuffer(pipe.received[received], session).apply { readVarInt() }).handle(session)
            assertEquals(pipe.queued.size, 0)
            val contents = arrayOfNulls<ItemStack>(46)
            contents[0] = session.registries.stack("stick").copy(count = 4)
            contents[1] = session.registries.stack("oak_planks")
            contents[4] = session.registries.stack("oak_planks")
            menu.setItems(contents)
            assertEquals(menu.show(), "stick" to 4)
            menu.setItem(0, session.registries.stack("oak_button"))
            assertEquals(menu.show(), "oak_button" to 1)
        }
    }

    fun `only refusals in the own menu or the open one are acknowledged`() {
        for (protocol in listOf(47, 340, 754)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            session.menu()
            for ((container, acknowledged) in mapOf(0 to true, 1 to true, 2 to false)) {
                val received = pipe.received.size
                session.answer(pipe, -7, container, accepted = false)
                val ping = PlayInByteBuffer(pipe.received[received], session).apply { readVarInt() }
                PingS2CP(ping).handle(session)
                val pong = (session.connection as TestNetwork).take() as PongC2SP?
                assertEquals(pong?.payload, if (acknowledged) ClickAnswer.refusal(container, -7) else null, "$protocol $container")
            }
        }
        val session = session(ViaTranslation.CLIENT.version) // here it is a number like any other
        PingS2CP(PlayInByteBuffer(OutByteBuffer().apply { writeInt(ClickAnswer.refusal(2, 1)) }.toArray(), session)).handle(session)
        assertTrue((session.connection as TestNetwork).take() is PongC2SP)
    }

    fun `each menu counts its clicks from 1 in 16 bits`() {
        val session = session(754)
        val pipe = pipe(754)
        val inventory = session.ownGrid()
        assertEquals(session.actions(pipe), listOf(1, 2))
        val menu = session.menu(37 to ("oak_log" to 9))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        assertEquals(session.actions(pipe), listOf(1))
        repeat(Short.MAX_VALUE - 2) { menu.numberClick() }
        repeat(2) { ContainerClicks.click(menu, 1, 1, Container.PICKUP) }
        val actions = session.actions(pipe)
        assertEquals(actions, listOf(Short.MAX_VALUE.toInt(), Short.MIN_VALUE.toInt()))
        session.answer(pipe, actions[0])
        session.tell(menu, "oak_planks", 4)
        assertNull(menu[0])
        session.answer(pipe, actions[1])
        assertEquals(menu.show(), "oak_planks" to 4)
        session.player.items.opened = inventory
        ContainerClicks.click(inventory, 2, 1, Container.PICKUP)
        assertEquals(session.actions(pipe), listOf(3))
    }

    /** The player's own inventory, open, with a log taken from the hotbar into its grid. */
    private fun PlaySession.ownGrid(): Container {
        val inventory = player.items.inventory
        player.items.opened = inventory
        inventory.setItem(36, registries.stack("oak_log").copy(count = 5))
        ContainerClicks.click(inventory, 36, 0, Container.PICKUP)
        ContainerClicks.click(inventory, 1, 1, Container.PICKUP)
        return inventory
    }

    private fun PlaySession.tell(container: Container, item: String, count: Int = 1) = container.setItem(0, registries.stack(item).copy(count = count))

    /** Measured on 1.12.2: a click that reaches the server while another menu is open there is never answered, neither then nor later. */
    fun `a menu that opens or closes ends the wait for an answer`() {
        val ways: Map<String, PlaySession.() -> Unit> = mapOf(
            "opened by the server" to { player.items.openFromServer(CraftingMenu(this, ContainerTestUtil.menuType("crafting"), null, 1)) },
            "closed by the server" to { player.items.closeFromServer(0) },
            "closed by the player" to { player.items.inventory.close() },
            "respawn" to { player.items.closeForRespawn() },
        )
        for ((name, way) in ways) {
            val session = session(754)
            val inventory = session.ownGrid()
            session.tell(inventory, "oak_button")
            assertNull(inventory[0], name)
            way(session)
            session.player.items.opened = inventory
            assertNull(inventory[0], name)
            if (name != "opened by the server") { // the server empties the grid
                inventory.setItem(1, null)
                inventory.setItem(1, session.registries.stack("oak_log"))
            }
            session.tell(inventory, "oak_planks", 4)
            assertEquals(inventory.show(), "oak_planks" to 4, name)
        }
    }

    fun `a late answer does not show the result of another grid`() {
        val session = session(754)
        val pipe = pipe(754)
        val inventory = session.ownGrid()
        val late = session.actions(pipe)
        inventory.close()
        session.player.items.opened = inventory
        inventory.setItem(1, null)
        inventory.setItem(36, session.registries.stack("oak_log").copy(count = 4))
        ContainerClicks.click(inventory, 36, 0, Container.PICKUP)
        ContainerClicks.click(inventory, 2, 1, Container.PICKUP)
        val actions = session.actions(pipe)
        session.tell(inventory, "oak_planks", 4)
        for (action in late + actions[0]) {
            session.answer(pipe, action, container = 0)
            assertNull(inventory[0])
        }
        session.tell(inventory, "oak_button")
        session.answer(pipe, actions[1], container = 0)
        assertEquals(inventory.show(), "oak_button" to 1)
    }

    /** Without an answer nothing says which grid the result is of; all contents do. */
    fun `a result whose click is never answered is not shown until all contents come`() {
        val session = session(754)
        val menu = session.menu(37 to ("oak_log" to 2))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 1, 0, Container.PICKUP)
        session.tell(menu, "oak_planks", 4)
        repeat(3 * ToldResult.MAX_WAIT) {
            menu.tickWaiting()
            assertNull(menu[0])
        }
        menu.setItems(Array(menu.size) { if (it == 0) session.registries.stack("oak_planks").copy(count = 4) else menu[it] })
        assertEquals(menu.show(), "oak_planks" to 4)
    }

    /** Measured on 1.12.2: the grid of the closed inventory is emptied without a word on the result, also when the click was sent just before. */
    fun `a closed inventory forgets its result`() {
        val session = session(340)
        val pipe = pipe(340)
        val inventory = session.ownGrid()
        session.tell(inventory, "oak_planks", 4)
        session.answer(pipe, session.actions(pipe).last(), container = 0)
        assertEquals(inventory.show(), "oak_planks" to 4)
        inventory.close()
        session.player.items.opened = inventory
        ContainerClicks.click(inventory, 40, 0, Container.PICKUP)
        assertNull(inventory[0])

        session.player.items.opened = null
        session.tell(inventory, "oak_planks", 4) // of the click sent just before
        inventory.setItem(1, null)
        assertNull(inventory[0])
        session.player.items.opened = inventory
        inventory.setItem(36, session.registries.stack("oak_log"))
        ContainerClicks.click(inventory, 36, 0, Container.PICKUP)
        ContainerClicks.click(inventory, 1, 0, Container.PICKUP)
        assertNull(inventory[0])
    }

    fun `new cells do not keep a result whose replacement waits`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(1 to ("oak_log" to 1), 38 to ("dirt" to 7), result = "oak_planks" to 4)
        ContainerClicks.click(menu, 38, 0, Container.PICKUP)
        session.tell(menu, "stick", 4)
        menu.setItem(1, session.registries.stack("oak_planks"))
        assertNull(menu[0])
        menu.setItem(4, session.registries.stack("oak_planks"))
        assertNull(menu[0])
        session.answer(pipe, session.actions(pipe).single())
        assertEquals(menu.show(), "stick" to 4)
    }

    /** The recipe book fills the grid on the server, which tells the result before the cells. */
    fun `a grid the server changes keeps the result told before`() {
        val session = session(754)
        val menu = session.menu()
        menu.setItem(0, session.registries.stack("oak_planks").copy(count = 4))
        menu.setItem(1, session.registries.stack("oak_log"))
        assertEquals(menu.show(), "oak_planks" to 4)
    }

    private fun grid(protocol: Int, vararg cells: Pair<Int, String>, size: Int = 9): Pair<String, Int>? {
        val session = session(protocol)
        ViaTranslation.prepare(protocol)
        if (size == 9) return session.menu(*cells.map { (cell, item) -> cell to (item to 1) }.toTypedArray()).show()
        val inventory = session.player.items.inventory
        for ((cell, item) in cells) inventory.setItem(cell, session.registries.stack(item))
        return inventory.show()
    }

    private fun all(vararg cells: Int, item: String) = cells.map { it to item }.toTypedArray()

    /** Every recipe was tried on 1.8.9, 1.9, 1.9.2, 1.9.4, 1.10.2, 1.11 and 1.11.2. */
    fun `servers before 1_12 leave the result to the client`() {
        val table = all(1, 2, 4, 5, item = "oak_planks")
        for (protocol in listOf(47, 210, 316)) {
            assertEquals(grid(protocol, *table), "crafting_table" to 1)
            assertEquals(grid(protocol, *all(5, 6, 8, 9, item = "oak_planks")), "crafting_table" to 1, "elsewhere")
            assertEquals(grid(protocol, *all(1, 2, 3, 4, item = "birch_planks"), size = 4), "crafting_table" to 1)
            assertEquals(grid(protocol, 1 to "oak_planks", 2 to "birch_planks", 4 to "spruce_planks", 5 to "acacia_planks"), "crafting_table" to 1, "mixed")
            assertEquals(grid(protocol, *table, 9 to "oak_planks"), null, "one more")
            assertEquals(grid(protocol, 2 to "iron_ingot", 5 to "iron_ingot", 8 to "stick"), "iron_sword" to 1)
            for (side in listOf(1, 3)) {
                val axe = grid(protocol, 2 to "iron_ingot", side to "iron_ingot", side + 3 to "iron_ingot", 5 to "stick", 8 to "stick")
                assertEquals(axe, "iron_axe" to 1, "mirrored")
            }
            assertEquals(grid(protocol, 9 to "coal", 2 to "blaze_powder", 4 to "gunpowder"), "fire_charge" to 3, "in any order")
            assertEquals(grid(protocol, *all(1, 2, 3, item = "white_wool"), *all(4, 5, 6, item = "oak_planks")), "red_bed" to 1, "the only bed")
        }
        for (protocol in listOf(340, 754)) assertEquals(grid(protocol, *table), null)
    }

    fun `a server before 1_12 makes only what it knows`() {
        fun boat(protocol: Int) = grid(protocol, *all(1, 3, 4, 5, 6, item = "birch_planks"))
        assertEquals(listOf(47, 210, 316).map(::boat), listOf("oak_boat" to 1, "birch_boat" to 1, "birch_boat" to 1))
        fun nuggets(protocol: Int) = grid(protocol, 1 to "iron_ingot")
        assertEquals(listOf(47, 210, 315, 316).map(::nuggets), listOf(null, null, null, "iron_nugget" to 9))
        fun observer(protocol: Int) = grid(protocol, *all(1, 2, 3, 7, 8, 9, item = "cobblestone"), 4 to "redstone", 5 to "redstone", 6 to "quartz")
        assertEquals(listOf(47, 210, 315).map(::observer), listOf(null, null, "observer" to 1))
        fun crystal(protocol: Int) = grid(protocol, *all(1, 2, 3, 4, 6, 7, 9, item = "glass"), 5 to "ender_eye", 8 to "ghast_tear")
        assertEquals(listOf(47, 107).map(::crystal), listOf(null, "end_crystal" to 1))
        fun concrete(protocol: Int) = grid(protocol, 1 to "red_dye", *all(2, 3, 4, 5, item = "sand"), *all(6, 7, 8, 9, item = "gravel"))
        assertEquals(listOf(47, 316).map(::concrete), listOf(null, null))
    }

    /** Measured: a worn bow makes no dispenser, also when it can not break; a named or enchanted one does. */
    fun `a worn item makes nothing on a server before 1_12`() {
        val dispenser = "dispenser" to 1
        val damage = minecraft("damage") to 5
        val unbreakable = minecraft("unbreakable") to Unit
        val bows = listOf(mapOf(damage) to null, mapOf(damage, unbreakable) to null, mapOf(unbreakable) to dispenser, mapOf(minecraft("repair_cost") to 5) to dispenser)
        for ((components, result) in bows) {
            val session = session(47)
            val menu = session.menu(*all(1, 2, 3, 4, 6, 7, 9, item = "cobblestone").map { (cell, item) -> cell to (item to 1) }.toTypedArray(), 8 to ("redstone" to 1))
            menu.setItem(5, session.registries.stack("bow").copy(components = ItemComponents(components)))
            assertEquals(menu.show(), result, "$components")
        }
    }

    /** Measured on 1.8.9 to 1.11.2. */
    fun `servers before 1_12 take any wool and planks for a bed, 1_8 any planks for a boat`() {
        for (protocol in listOf(47, 107, 210, 316)) {
            assertEquals(grid(protocol, 1 to "red_wool", 2 to "blue_wool", 3 to "white_wool", 4 to "oak_planks", 5 to "birch_planks", 6 to "dark_oak_planks"), "red_bed" to 1, "$protocol")
            assertEquals(grid(protocol, *all(4, 5, 6, item = "blue_wool"), *all(7, 8, 9, item = "birch_planks")), "red_bed" to 1, "$protocol")
            assertNull(grid(protocol, 1 to "red_bed", 2 to "blue_dye"), "$protocol")
            assertEquals(grid(protocol, 1 to "white_wool", 2 to "bone_meal"), "white_wool" to 1, "$protocol")
            val boat = grid(protocol, *all(1, 3, 4, 5, item = "birch_planks"), 6 to "acacia_planks")
            assertEquals(boat, if (protocol == 47) "oak_boat" to 1 else null, "$protocol")
            val apple = grid(protocol, *all(1, 2, 3, 4, 6, 7, 8, 9, item = "gold_block"), 5 to "apple")
            assertEquals(apple, if (protocol == 47) "enchanted_golden_apple" to 1 else null, "$protocol")
        }
    }

    /** Measured: servers before 1.12 take a click for a craft only when it names the result, and a key even without. */
    fun `every kind of first click takes the result of a server before 1_12`() {
        fun clicks(protocol: Int, run: (Container) -> Unit): Pair<List<List<Int?>>, Container> {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val menu = session.menu(1 to ("oak_log" to 5))
            assertEquals(menu.show(), "oak_planks" to 4)
            run(menu)
            return session.clicks(pipe).map { listOf(it[0], it[1], it[3]) } to menu
        }
        for (protocol in listOf(47, 210, 316)) {
            clicks(protocol) { repeat(2) { _ -> ContainerClicks.click(it, 0, 0, Container.PICKUP) } }.let { (sent, menu) ->
                assertEquals(sent, List(2) { listOf(0, 0, 4) }, "$protocol")
                assertEquals(menu.floating!!.count, 8)
                assertEquals(menu.show(1), "oak_log" to 3)
            }
            clicks(protocol) { ContainerClicks.click(it, 0, 0, Container.QUICK_MOVE) }.let { (sent, menu) ->
                assertEquals(sent, listOf(listOf(0, 1, 4)), "$protocol")
                assertEquals(menu.show(45), "oak_planks" to 20)
                assertNull(menu[0])
            }
            clicks(protocol) { ContainerClicks.click(it, 0, 4, Container.SWAP) }.let { (sent, menu) ->
                assertEquals(sent.map { it[0] to it[1] }, listOf(0 to 2), "$protocol")
                assertEquals(menu.show(41), "oak_planks" to 4)
            }
            clicks(protocol) { ContainerClicks.click(it, 0, 1, Container.THROW) }.let { (sent, menu) ->
                assertEquals(sent.map { it[0] to it[1] }, listOf(0 to 4), "$protocol")
                assertEquals(menu.show(1), "oak_log" to 4)
            }
        }
    }

    /** What the server names in its own version is what it gets back, without anything the translation adds. */
    fun `the result a server before 1_12 gets named is its own item`() {
        val session = session(47)
        val menu = session.menu(2 to ("diamond" to 1), 5 to ("diamond" to 1), 8 to ("stick" to 1))
        assertEquals(menu.show(), "diamond_sword" to 1)
        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        val items = ArrayList<ViaItem?>()
        session.clicks(pipe(47), items)
        assertEquals(items.single()!!.let { Triple(it.identifier(), it.amount(), it.tag()) }, Triple(276, 1, null))
    }

    /** With other notes of the translation a crafted stack would not go onto one the server sent. */
    fun `the result worked out is the one the server would send`() {
        for (protocol in listOf(47, 110, 316)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val menu = session.menu(1 to ("oak_planks" to 1), 4 to ("oak_planks" to 1))
            val packet = PacketWrapper.create(if (protocol == 47) ClientboundPackets1_8.CONTAINER_SET_SLOT else ClientboundPackets1_9_3.CONTAINER_SET_SLOT, Unpooled.buffer(), pipe.user)
            val buffer = Unpooled.buffer()
            Types.VAR_INT.writePrimitive(buffer, packet.id)
            buffer.writeByte(1)
            buffer.writeShort(0)
            Types.ITEM1_8.write(buffer, DataItem(280, 4, 0.toShort(), null))
            pipe.channel.writeInbound(ByteBufUtil.getBytes(buffer).message())
            val read = PlayInByteBuffer(pipe.received.last(), session)
            assertEquals(release.s2c[ProtocolStates.PLAY, read.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!!["container_set_slot"])
            val told = ContainerItemS2CP(read).stack
            assertEquals(menu.show(), "stick" to 4)
            assertTrue(ItemRules.same(menu[0], told), "$protocol: ${menu[0]!!.components}, ${told!!.components}")
        }
    }

    /** The last item id and count a click named. */
    private fun PlaySession.named(pipe: Pipe) = clicks(pipe).last().takeLast(2)

    private val oldPlanks = 5 // item id before 1.13

    /** Measured on 1.16.5: the server tells the result of each click right before its answer. */
    fun `a result told late belongs to the grid its click left`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 9))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        for (cell in listOf(1, 2, 4, 5)) ContainerClicks.click(menu, cell, 1, Container.PICKUP)
        val actions = session.actions(pipe)
        session.answer(pipe, actions[0])
        session.tell(menu, "oak_button") // of the first plank
        assertNull(menu[0])
        for (action in actions.drop(1)) {
            session.answer(pipe, action)
            assertNull(menu[0])
        }
    }

    /** What the server sets in the grid is there for every click it did not answer yet, but what the clicks left stays different. */
    fun `a cell the server sets does not make the unanswered clicks leave the same grid`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 9))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        for (cell in listOf(1, 4)) ContainerClicks.click(menu, cell, 1, Container.PICKUP)
        val actions = session.actions(pipe)
        session.answer(pipe, actions[0])
        menu.setItem(9, session.registries.stack("dirt"))
        session.tell(menu, "oak_button")
        session.answer(pipe, actions[1])
        assertNull(menu[0])
        session.tell(menu, "stick", 4)
        session.answer(pipe, actions[2])
        assertEquals(menu.show(), "stick" to 4)
    }

    /** The click met another item in the cell than this client thought. */
    fun `what a click leaves of a cell the server set before is not known`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 9))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 1, 1, Container.PICKUP)
        val actions = session.actions(pipe)
        session.answer(pipe, actions[0])
        menu.setItem(1, session.registries.stack("dirt"))
        session.tell(menu, "oak_button")
        session.answer(pipe, actions[1])
        assertNull(menu[0])
    }

    fun `a result whose click is too old does not go to a later grid`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 9))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 1, 1, Container.PICKUP)
        session.tell(menu, "oak_button")
        repeat(ToldResult.MAX_WAIT / 2) { menu.tickWaiting() }
        ContainerClicks.click(menu, 4, 1, Container.PICKUP)
        repeat(2 * ToldResult.MAX_WAIT) {
            menu.tickWaiting()
            assertNull(menu[0])
        }
        session.tell(menu, "stick", 4) // of that click, too late
        assertNull(menu[0])
        session.answer(pipe, session.actions(pipe).last())
        repeat(2 * ToldResult.MAX_WAIT) { menu.tickWaiting() }
        assertNull(menu[0])
        session.tell(menu, "stick", 4) // no click is left that it could be of
        assertEquals(menu.show(), "stick" to 4)
    }

    /** More clicks than are kept, without a tick between them, and answers to other clicks. */
    fun `a burst of clicks and replies that fit none change nothing and do not pile up`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 64), 1 to ("oak_log" to 1), result = "oak_planks" to 4)
        fun state() = (0 until menu.size).map { menu.show(it) } to menu.floating?.count
        val actions = List(300) {
            ContainerClicks.click(menu, 37, 0, Container.PICKUP)
            session.actions(pipe).single()
        }
        assertEquals(menu.unanswered().size, ToldResult.MAX_CLICKS)
        assertEquals(actions, (1..300).toList())
        val before = state()
        val answered = pipe.queued.size
        for (action in listOf(0, -5, 20000) + actions.take(300 - ToldResult.MAX_CLICKS)) {
            session.tell(menu, "oak_button")
            session.answer(pipe, action)
            assertEquals(state(), before, "$action")
        }
        assertEquals(pipe.queued.size - answered, 3 + 300 - ToldResult.MAX_CLICKS)
        assertEquals(menu.unanswered().size, ToldResult.MAX_CLICKS)
        session.tell(menu, "oak_button", 2)
        session.answer(pipe, actions.last())
        assertEquals(menu.show(), "oak_button" to 2)
        assertEquals(menu.unanswered().size, 0)
    }

    /** It can be the one of an earlier grid. The next click that is answered, or refused, ends that. */
    fun `a result told after its click was given up on does not count`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 9))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 1, 1, Container.PICKUP)
        repeat(ToldResult.MAX_WAIT) { menu.tickWaiting() }
        session.tell(menu, "oak_button")
        repeat(3 * ToldResult.MAX_WAIT) {
            menu.tickWaiting()
            assertNull(menu[0])
        }
        menu.setItems(Array(menu.size) { if (it == 0) session.registries.stack("oak_button") else menu[it] })
        assertEquals(menu.show(), "oak_button" to 1)
        session.tell(menu, "stick") // may still be the one of the click
        assertEquals(menu.show(), "oak_button" to 1)

        ContainerClicks.click(menu, 4, 1, Container.PICKUP)
        session.tell(menu, "stick", 4) // may still be the one of the click before
        session.answer(pipe, session.actions(pipe).last())
        assertNull(menu[0])
        ContainerClicks.click(menu, 2, 1, Container.PICKUP)
        session.tell(menu, "stick", 4)
        session.answer(pipe, session.actions(pipe).last())
        assertEquals(menu.show(), "stick" to 4)

        ContainerClicks.click(menu, 5, 1, Container.PICKUP)
        repeat(ToldResult.MAX_WAIT) { menu.tickWaiting() }
        session.tell(menu, "oak_button")
        assertNull(menu[0])
        session.player.items.opened = menu
        ClickAnswer.acknowledges(session, ClickAnswer.refusal(1, session.actions(pipe).last()))
        session.tell(menu, "oak_button")
        assertEquals(menu.show(), "oak_button" to 1)
    }

    /** The answer to a click that told no result of its own brings no one else's into its grid; all contents still count at once. */
    fun `a result told after its click expired does not come with the answer to the next one`() {
        for (protocol in listOf(393, 404, 498, 578, 754)) for (answered in listOf(false, true)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val menu = session.menu(37 to ("oak_planks" to 9))
            ContainerClicks.click(menu, 37, 0, Container.PICKUP)
            session.answer(pipe, session.actions(pipe).single())
            ContainerClicks.click(menu, 1, 1, Container.PICKUP)
            repeat(ToldResult.MAX_WAIT / 2) { menu.tickWaiting() }
            ContainerClicks.click(menu, 4, 1, Container.PICKUP)
            repeat(ToldResult.MAX_WAIT / 2) { menu.tickWaiting() }
            val (expired, pending) = session.actions(pipe)
            session.tell(menu, "oak_button")
            if (answered) session.answer(pipe, expired)
            assertNull(menu[0], "$protocol")
            session.answer(pipe, pending)
            assertNull(menu[0], "$protocol")

            // the next click has its own again
            ContainerClicks.click(menu, 2, 1, Container.PICKUP)
            session.tell(menu, "stick")
            session.answer(pipe, session.actions(pipe).single())
            assertEquals(menu.show(), "stick" to 1, "$protocol")
        }
    }

    fun `a result told late comes with the late answer to its click`() {
        for (protocol in listOf(393, 404, 498, 578, 754)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val menu = session.menu(37 to ("oak_log" to 9))
            ContainerClicks.click(menu, 37, 0, Container.PICKUP)
            session.answer(pipe, session.actions(pipe).single())
            ContainerClicks.click(menu, 1, 1, Container.PICKUP)
            ContainerClicks.click(menu, 38, 1, Container.PICKUP)
            val (crafting, other) = session.actions(pipe)
            repeat(2 * ToldResult.MAX_WAIT) { menu.tickWaiting() }
            session.tell(menu, "oak_planks", 4)
            assertNull(menu[0], "$protocol")
            session.answer(pipe, crafting)
            assertEquals(menu.show(), "oak_planks" to 4, "$protocol")
            session.answer(pipe, other)
            assertEquals(menu.show(), "oak_planks" to 4, "$protocol")
        }
    }

    fun `all contents show their result at once while a click expired and another is pending`() {
        for (protocol in listOf(393, 404, 498, 578, 754)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val menu = session.menu(37 to ("oak_planks" to 9))
            ContainerClicks.click(menu, 37, 0, Container.PICKUP)
            ContainerClicks.click(menu, 1, 1, Container.PICKUP)
            repeat(ToldResult.MAX_WAIT / 2) { menu.tickWaiting() }
            ContainerClicks.click(menu, 4, 1, Container.PICKUP)
            repeat(ToldResult.MAX_WAIT / 2) { menu.tickWaiting() }
            session.tell(menu, "oak_button")
            menu.setItems(Array(menu.size) { if (it == 0) session.registries.stack("stick").copy(count = 4) else menu[it] })
            assertEquals(menu.show(), "stick" to 4, "$protocol")
            session.answer(pipe, session.actions(pipe).last())
            assertEquals(menu.show(), "stick" to 4, "$protocol")
        }
    }

    /** The click after the one given up on does not take over what may be the result of that one. */
    fun `a result that waits goes with the click given up on`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 9))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 1, 1, Container.PICKUP)
        repeat(ToldResult.MAX_WAIT / 2) { menu.tickWaiting() }
        session.tell(menu, "oak_button")
        ContainerClicks.click(menu, 1, 1, Container.PICKUP) // the same grid with one more
        repeat(ToldResult.MAX_WAIT / 2) { menu.tickWaiting() }
        session.answer(pipe, session.actions(pipe).last())
        assertNull(menu[0])
    }

    /** All contents are sent for other reasons than a refusal, too. */
    fun `the result of a click behind all contents is not one of theirs`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_planks" to 9), 1 to ("oak_log" to 2), result = "oak_planks" to 4)
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 2, 1, Container.PICKUP)
        val actions = session.actions(pipe)
        val contents = arrayOfNulls<ItemStack>(46)
        contents[0] = session.registries.stack("oak_planks").copy(count = 4)
        contents[1] = session.registries.stack("oak_log").copy(count = 2)
        menu.setItems(contents)
        assertEquals(menu.show(), "oak_planks" to 4)
        for (action in actions) {
            session.tell(menu, "stick")
            session.answer(pipe, action)
            assertEquals(menu.show(), "oak_planks" to 4)
        }
        session.tell(menu, "stick")
        assertEquals(menu.show(), "stick" to 1)
    }

    /** Packets on the cursor, a slot of the menu and one of the inventory arrive in the middle of a click. */
    fun `packets wait for the end of a click`() {
        val session = session(754)
        fun packet(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(session).apply(write).toArray(), session)
        val stone = session.registries.stack("stone")
        val packets = listOf(
            SetCursorItemS2CP(packet { writeItemStack(stone) }),
            SetPlayerInventoryS2CP(packet { writeVarInt(20); writeItemStack(stone) }),
            ContainerItemS2CP(packet { writeVarInt(1); writeVarInt(0); writeShort(3); writeItemStack(stone) }),
        )
        val threads = ArrayList<Thread>()
        var waiting = emptyList<Boolean>()
        val menu = object : Container(session, ContainerTestUtil.menuType("crafting"), null, 1) {
            init {
                playerBlock(8, 84)
            }

            override fun beforeClick(slotIndex: Int, button: Int, mode: Int) {
                for (packet in packets) threads += thread(isDaemon = true) { packet.handle(session) }
                Thread.sleep(300)
                waiting = threads.map { it.isAlive }
            }
        }
        session.player.items.containers[1] = menu
        session.player.items.opened = menu
        menu.setItem(0, session.registries.stack("dirt"))
        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        assertEquals(waiting, List(3) { true })
        for (thread in threads) thread.join(10_000)
        assertEquals(menu.floating?.id, "stone") // behind the click
        assertEquals(menu[3]?.id, "stone")
        assertEquals(session.player.items.inventory.getInventoryItem(20)?.id, "stone")
        assertNull(menu[0])
    }

    /** The menu stays the open one, and its result there, until the click is through. */
    fun `a close from the server waits for the end of a click`() {
        val session = session(754)
        val items = session.player.items
        val closing = ArrayList<Thread>()
        var during: Pair<Container?, Container?>? = null
        val menu = object : Container(session, ContainerTestUtil.menuType("crafting"), null, 1) {
            init {
                playerBlock(8, 84)
            }

            override fun beforeClick(slotIndex: Int, button: Int, mode: Int) {
                closing += thread(isDaemon = true) { items.closeFromServer(1) }
                Thread.sleep(300)
                during = items.opened to items.containers[1]
            }
        }
        items.containers[1] = menu
        items.opened = menu
        menu.setItem(0, session.registries.stack("dirt"))
        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        assertEquals(during, menu to menu)
        closing.single().join(10_000)
        assertFalse(closing.single().isAlive)
        assertNull(items.opened)
        assertNull(items.containers[1])
    }

    private fun CraftingMenu.unanswered(): Collection<*> {
        val told = CraftingMenu::class.java.declaredFields.single { it.type == ToldResult::class.java }.apply { isAccessible = true }.get(this)
        return ToldResult::class.java.getDeclaredField("unanswered").apply { isAccessible = true }.get(told) as Collection<*>
    }

    fun `clicks without an end do not pile up`() {
        val session = session(754)
        val menu = session.menu(37 to ("oak_planks" to 9))
        repeat(5 * ToldResult.MAX_WAIT) {
            ContainerClicks.click(menu, 37, 0, Container.PICKUP)
            menu.tickWaiting()
        }
        assertTrue(menu.unanswered().size <= ToldResult.MAX_WAIT)
    }

    /** The server empties the grid as if the player had closed it, and tells the cells later. */
    fun `a menu the server closes forgets its result`() {
        for (protocol in listOf(47, 316, 340, 754)) {
            val session = session(protocol)
            val inventory = session.player.items.inventory
            session.player.items.opened = inventory
            for (cell in listOf(1, 3)) inventory.setItem(cell, session.registries.stack("oak_planks"))
            session.tell(inventory, "stick", 4)
            assertEquals(inventory.show(), "stick" to 4)
            session.player.items.closeFromServer(0)
            assertNull(inventory[0], "$protocol")
            session.tell(inventory, "stick", 4) // of a click sent just before
            session.player.items.opened = inventory
            assertNull(inventory[0], "$protocol")
            inventory.setItem(1, null)
            assertNull(inventory[0], "$protocol")
            inventory.setItem(3, null)
            assertNull(inventory[0], "$protocol")
        }
    }

    /** The server closes the inventory while the client has a table open: its grid is emptied as well. */
    fun `an inventory the server closes behind another menu forgets its result`() {
        for (protocol in listOf(47, 316, 340, 754)) {
            val session = session(protocol)
            val inventory = session.player.items.inventory
            for (cell in listOf(1, 3)) inventory.setItem(cell, session.registries.stack("oak_planks"))
            session.tell(inventory, "stick", 4)
            session.menu()
            session.player.items.closeFromServer(0)
            session.player.items.opened = inventory
            assertNull(inventory[0], "$protocol")
            inventory.setItem(1, null)
            assertNull(inventory[0], "$protocol")
        }
    }

    fun `a result told for the grid there is now counts and is named`() {
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(37 to ("oak_log" to 1))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 1, 1, Container.PICKUP)
        val actions = session.actions(pipe)
        session.answer(pipe, actions[0])
        session.tell(menu, "oak_button")
        assertNull(menu[0])
        session.answer(pipe, actions[1])
        assertEquals(menu.show(), "oak_button" to 1)

        // another item there and back, with an answer that tells of the grid between
        menu.setItem(38, session.registries.stack("dirt"))
        ContainerClicks.click(menu, 38, 0, Container.PICKUP)
        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        ContainerClicks.click(menu, 38, 0, Container.PICKUP)
        val (_, placed) = session.actions(pipe)
        session.tell(menu, "stick")
        session.answer(pipe, placed)
        assertEquals(menu.show(), "oak_button" to 1)
        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        assertEquals(session.named(pipe), listOf(session.probe(pipe, "oak_button"), 1))
    }

    /** A dialog or the like over the inventory: the server learns nothing of it. */
    fun `a covered inventory keeps what the server told`() {
        for (protocol in listOf(47, 340)) for (told in listOf(null, "oak_button")) {
            val session = session(protocol)
            val inventory = session.player.items.inventory
            session.player.items.opened = inventory
            inventory.setItem(1, session.registries.stack("oak_log"))
            inventory.setItem(0, told?.let { session.registries.stack(it) })
            inventory.onClose()
            assertEquals(inventory[0]?.id, told, "$protocol")
            inventory.setItem(36, session.registries.stack("dirt"))
            assertEquals(inventory[0]?.id, told, "$protocol")
        }
    }

    /** Measured on 1.8.9 and 1.12.2: the server empties the grid and tells each cell, but not the result. */
    fun `a closed inventory opened again at once shows no result of the cells the server empties`() {
        for (protocol in listOf(47, 340)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val inventory = session.player.items.inventory
            session.player.items.opened = inventory
            for (cell in listOf(1, 3)) inventory.setItem(cell, session.registries.stack("oak_planks"))
            session.tell(inventory, "stick", 4)
            assertEquals(inventory.show(), "stick" to 4)
            inventory.close()
            assertNull(inventory[0], "$protocol")
            session.player.items.opened = inventory
            assertNull(inventory[0], "$protocol")
            session.actions(pipe)
            ContainerClicks.click(inventory, 0, 0, Container.SWAP)
            assertEquals(session.actions(pipe).size, 1)
            assertNull(inventory[0], "$protocol")
            inventory.setItem(1, null)
            assertNull(inventory[0], "$protocol") // a single plank would be a button
            inventory.setItem(3, null)
            assertNull(inventory[0])
            inventory.setItem(1, session.registries.stack("oak_planks"))
            assertEquals(inventory.show(), if (protocol == 47) "oak_button" to 1 else null)
        }
    }

    /** A server that leaves the grid as it is. */
    fun `a closed inventory shows its result again after a while`() {
        val session = session(47)
        val inventory = session.player.items.inventory
        session.player.items.opened = inventory
        inventory.setItem(1, session.registries.stack("oak_log"))
        inventory.close()
        session.player.items.opened = inventory
        repeat(ToldResult.MAX_WAIT) { inventory.tickWaiting() }
        assertEquals(inventory.show(), "oak_planks" to 4)
    }

    /** Exactly what a 1.8 server reads, to the last click. */
    fun `results are picked up, put down and moved onto the rest in a row`() {
        val session = session(47)
        val menu = session.menu(1 to ("oak_log" to 5))
        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        ContainerClicks.click(menu, 40, 0, Container.PICKUP)
        ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
        assertEquals(session.clicks(pipe(47)), listOf(listOf(0, 0, oldPlanks, 4), listOf(40, 0, null, null), listOf(0, 1, oldPlanks, 4)))
        assertNull((session.connection as TestNetwork).take())
        assertEquals(menu.show(40), "oak_planks" to 20)
        assertNull(menu[0])
        assertNull(menu[1])
        assertNull(menu.floating)
    }

    /** Only the server knows how far a map this client never saw can be enlarged, and what it tells of the result does not count: the clicks name nothing. */
    fun `an unknown map makes nothing before 1_12`() {
        for (protocol in listOf(47, 316)) {
            val session = session(protocol)
            val menu = session.menu(*all(1, 2, 3, 4, 6, 7, 8, 9, item = "paper").map { (cell, item) -> cell to (item to 2) }.toTypedArray(), 5 to ("filled_map" to 1))
            assertNull(menu[0])
            val contents = arrayOfNulls<ItemStack>(46)
            contents[0] = session.registries.stack("filled_map")
            for (cell in 1..9) contents[cell] = session.registries.stack(if (cell == 5) "filled_map" else "paper")
            menu.setItems(contents)
            assertNull(menu[0])
            ContainerClicks.click(menu, 0, 4, Container.SWAP)
            ContainerClicks.click(menu, 0, 0, Container.PICKUP)
            assertEquals(session.clicks(pipe(protocol)), listOf(listOf(0, 2, null, null), listOf(0, 0, null, null)))
            assertNull(menu.floating)
        }
    }

    /** The server marks what the table does to the map: it gets back exactly the item it sent. */
    fun `a map is taken from the cartography table of an old server`() {
        val session = session(754)
        val probe = ContainerTestUtil.createChest(session)
        probe.setItem(0, session.registries.stack("filled_map"))
        ContainerClicks.click(probe, 0, 0, Container.PICKUP)
        val pipe = pipe(754)
        val map = session.clicks(pipe).single()[2]!!

        val menu = CartographyMenu(session, ContainerTestUtil.menuType("cartography_table"), null, 2)
        session.player.items.containers[2] = menu
        session.player.items.opened = menu
        menu.setItem(0, session.registries.stack("filled_map"))
        menu.setItem(1, session.registries.stack("paper"))
        val tag = CompoundTag().apply { putInt("map", 5); putInt("map_scale_direction", 1) }
        val buffer = Unpooled.buffer()
        Types.VAR_INT.writePrimitive(buffer, ClientboundPackets1_16_2.CONTAINER_SET_SLOT.id)
        buffer.writeByte(2)
        buffer.writeShort(2)
        Types.ITEM1_13_2.write(buffer, DataItem(map, 1, tag))
        pipe.channel.writeInbound(ByteBufUtil.getBytes(buffer).message())
        val packet = PlayInByteBuffer(pipe.received.last(), session)
        assertEquals(release.s2c[ProtocolStates.PLAY, packet.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!!["container_set_slot"])
        ContainerItemS2CP(packet).handle(session)

        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        val items = ArrayList<ViaItem?>()
        assertEquals(session.clicks(pipe, items), listOf(listOf(2, 0, map, 1)))
        assertEquals(items.single()!!.tag(), tag)
        assertNull(menu[2])
        assertEquals(menu.floating!!.id, "filled_map")
    }

    /** The carried map has lost the component that can not be written, the one the server is told still has it. */
    fun `a click naming a stack that can not be written is undone and not sent`() {
        val session = session(754)
        val menu = CartographyMenu(session, ContainerTestUtil.menuType("cartography_table"), null, 2)
        val map = session.registries.stack("filled_map")
        val paper = session.registries.stack("paper")
        val result = map.copy(components = ItemComponents(mapOf(minecraft("map_id") to 5, CartographyMenu.MAP_POST_PROCESSING to 1)))
        for ((slot, stack) in listOf(map, paper, result).withIndex()) menu.setItem(slot, stack)
        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        assertNull((session.connection as TestNetwork).take())
        for ((slot, stack) in listOf(map, paper, result).withIndex()) assertSame(menu[slot], stack)
        assertNull(menu.floating)
    }

    fun `the stonecutter cuts everything on an old server`() {
        val session = session(754)
        val menu = StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 1)
        menu.setItem(0, session.registries.stack("stone").copy(count = 8))
        menu.setItem(1, session.registries.stack("stone_bricks"))
        ContainerClicks.click(menu, 1, 0, Container.QUICK_MOVE)
        assertEquals(session.clicks(pipe(754)).single().last(), 1)
        assertNull(menu[0])
        assertEquals(menu[37]!!.count, 8)
    }

    /** Every release before 1.17. */
    private fun releases() = ProtocolVersion.getProtocols()
        .filter { it.versionType == VersionType.RELEASE && it.olderThan(ProtocolVersion.v1_17) && ViaTranslation.supports(it.version) }
        .map { it.version }.distinct()

    /** The packet numbers a server speaking [protocol] has for what it sends and reads. */
    private fun types(protocol: Int) = Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, ProtocolVersion.getProtocol(VersionType.RELEASE, protocol))!!
        .asReversed().mapNotNull { it.protocol().packetTypesProvider }

    private fun sent(protocol: Int, name: String) = types(protocol).firstNotNullOf { it.unmappedClientboundPacketTypes()[State.PLAY] }.typeByName(name)!!.id
    private fun read(protocol: Int, name: String) = types(protocol).firstNotNullOf { it.mappedServerboundPacketTypes()[State.PLAY] }.typeByName(name)!!.id

    private fun itemTypes(protocol: Int) = when {
        protocol < 393 -> Types.ITEM1_8 to Types.ITEM1_8_SHORT_ARRAY // 1.13
        protocol < 404 -> Types.ITEM1_13 to Types.ITEM1_13_SHORT_ARRAY // 1.13.2
        else -> Types.ITEM1_13_2 to Types.ITEM1_13_2_SHORT_ARRAY
    }

    /** The contents of the player's inventory as a server speaking [protocol] tells them, with [items] in the hotbar. */
    private fun PlaySession.contents(pipe: Pipe, protocol: Int, vararg items: ViaItem) {
        val buffer = Unpooled.buffer()
        Types.VAR_INT.writePrimitive(buffer, sent(protocol, "CONTAINER_SET_CONTENT"))
        buffer.writeByte(0)
        itemTypes(protocol).second.write(buffer, Array(46) { items.getOrNull(it - 36) })
        pipe.channel.writeInbound(ByteBufUtil.getBytes(buffer).message())
        val packet = PlayInByteBuffer(pipe.received.last(), this)
        assertEquals(release.s2c[ProtocolStates.PLAY, packet.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!!["container_set_content"])
        ContainerItemsS2CP(packet).handle(this)
    }

    /** What the server reads of the creative menu's [stack]. */
    private fun PlaySession.creative(pipe: Pipe, protocol: Int, stack: ItemStack): ViaItem {
        for (step in pipe.user.protocolInfo.pipeline.pipes()) pipe.user.getEntityTracker<EntityTracker>(step.javaClass)?.setInstaBuild(true) // else the translation drops it
        val buffer = PlayOutByteBuffer(this)
        buffer.writeVarInt(release.c2s[ProtocolStates.PLAY, DefaultPackets.C2S[ProtocolStates.PLAY]!![ItemStackCreateC2SP::class]])
        ItemStackCreateC2SP(40, stack).write(buffer)
        pipe.channel.writeAndFlush(buffer.toArray().message()).cause()?.let { throw it }
        val sent = pipe.channel.readOutbound<ArbitraryByteArray>() ?: throw AssertionError("not sent to $protocol")
        val read = Unpooled.wrappedBuffer(sent.array, sent.offset, sent.size)
        assertEquals(Types.VAR_INT.readPrimitive(read), read(protocol, "SET_CREATIVE_MODE_SLOT"))
        assertEquals(read.readShort(), 40.toShort())
        return itemTypes(protocol).first.read(read)!!
    }

    /** Measured: a book signed on 1.9 to 1.12.2 has pages like the first one; the translation writes them in another way, and these servers refuse a click that names them so. */
    fun `a signed book is named as the server has it`() {
        val pages = listOf("""{"text":"hello"}""", """{"text":"two \\"q\\""}""", "a", "", """"b"""", """["",{"text":"c","bold":true}]""")
        for (protocol in releases()) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val inventory = session.player.items.inventory
            session.player.items.opened = inventory
            val id = if (protocol < 393) 387 else session.probe(pipe, "written_book")
            val tag = CompoundTag().apply {
                putString("title", "T")
                putString("author", "Tester")
                put("pages", ListTag(StringTag::class.java).apply { for (page in pages) add(StringTag(page)) })
            }
            session.contents(pipe, protocol, DataItem(id, 2, 0.toShort(), tag.copy()))
            val book = inventory[36]!!
            fun named(count: Int, slot: Int, button: Int, mode: Int): ViaItem? {
                val items = ArrayList<ViaItem?>()
                ContainerClicks.click(inventory, slot, button, mode)
                session.clicks(pipe, items)
                items.single()?.let {
                    assertEquals(it.tag(), tag, "$protocol $slot $mode")
                    assertEquals(it.identifier() to it.amount(), id to count, "$protocol $slot $mode")
                }
                return items.single()
            }
            assertNotNull(named(2, 36, 0, Container.PICKUP), "$protocol")
            assertNull(named(2, 37, 1, Container.PICKUP)) // one into an empty slot
            assertNotNull(named(1, 37, 0, Container.PICKUP)) // the other onto it
            assertNotNull(named(2, 37, 0, Container.PICKUP))
            assertNull(named(2, 38, 0, Container.PICKUP))
            assertEquals(named(2, 38, 0, Container.QUICK_MOVE) != null, protocol < 335, "$protocol") // 1.12
            assertNull(named(2, 9, 3, Container.SWAP))
            assertEquals(inventory[39], book)
            val given = session.creative(pipe, protocol, book)
            assertEquals(given.tag(), tag, "$protocol")
            assertEquals(given.identifier() to given.amount(), id to 2)
            assertNull(named(1, 39, 0, Container.THROW))
            assertNotNull(named(1, 39, 0, Container.PICKUP))
        }
    }

    /** What the server sends of a menu [name], read by this client. */
    private fun Pipe.tell(session: PlaySession, protocol: Int, name: String, read: String, write: ByteBuf.() -> Unit): PlayInByteBuffer {
        val buffer = Unpooled.buffer()
        Types.VAR_INT.writePrimitive(buffer, sent(protocol, name))
        buffer.write()
        channel.writeInbound(ByteBufUtil.getBytes(buffer).message())
        val packet = PlayInByteBuffer(received.last(), session)
        assertEquals(release.s2c[ProtocolStates.PLAY, packet.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!![read], "$protocol")
        return packet
    }

    /** A merchant that gives [result] for one of [cost], as a server speaking [protocol] tells it. */
    private fun Pipe.offer(session: PlaySession, protocol: Int, cost: ViaItem, result: ViaItem) {
        val item = itemTypes(protocol).first
        val named = protocol < 477 // 1.14
        val packet = tell(session, protocol, if (named) "CUSTOM_PAYLOAD" else "MERCHANT_OFFERS", "merchant_offers") {
            if (named) {
                Types.STRING.write(this, if (protocol < 393) "MC|TrList" else "minecraft:trader_list")
                writeInt(1)
            } else Types.VAR_INT.writePrimitive(this, 1)
            writeByte(2)
            for (second in listOf(true, false)) {
                item.write(this, cost)
                item.write(this, result)
                writeBoolean(second)
                if (second) item.write(this, result)
                writeBoolean(false)
                writeInt(1) // uses
                writeInt(64)
                if (named) continue
                writeInt(3) // experience
                writeInt(0)
                writeFloat(0.05f)
                if (protocol >= 498) writeInt(0) // 1.14.4
            }
            if (named) return@tell
            Types.VAR_INT.writePrimitive(this, 2)
            Types.VAR_INT.writePrimitive(this, 5)
            writeBoolean(true)
            if (protocol >= 490) writeBoolean(true) // 1.14.3
        }
        VillagerTradesS2CP(packet).handle(session)
    }

    /** The offer's result takes the place of the one in the slot, also of what the server tells after it refused a click. */
    fun `a traded book is named as the server has it, also after all contents`() {
        for (protocol in releases()) for (mode in listOf(Container.PICKUP, Container.QUICK_MOVE)) {
            val session = session(protocol)
            val pipe = pipe(protocol)
            val network = session.connection as TestNetwork
            network.translation = pipe.user
            network.known = pipe.channel::writeOutbound
            val (emerald, written) = if (protocol < 393) listOf(388, 387) else listOf(session.probe(pipe, "emerald"), session.probe(pipe, "written_book"))
            val tag = CompoundTag().apply {
                putString("title", "T")
                putString("author", "Tester")
                put("pages", ListTag(StringTag::class.java).apply { for (page in listOf("""{"text":"hello"}""", "a", "")) add(StringTag(page)) })
            }
            val book = DataItem(written, 1, 0.toShort(), tag)
            val menu = MerchantMenu(session, ContainerTestUtil.menuType("merchant"), null, 1)
            session.player.items.containers[1] = menu
            session.player.items.opened = menu
            pipe.offer(session, protocol, DataItem(emerald, 1, 0.toShort(), null), book.copy())
            assertEquals(menu.offers.map { it.maxUsages to it.uses }, List(2) { 64 to 1 }, "$protocol")

            fun resync() {
                val contents = pipe.tell(session, protocol, "CONTAINER_SET_CONTENT", "container_set_content") {
                    writeByte(1)
                    itemTypes(protocol).second.write(this, arrayOfNulls<ViaItem>(39).also {
                        it[0] = DataItem(emerald, 3, 0.toShort(), null)
                        it[2] = book.copy()
                    })
                }
                val packet = ContainerItemsS2CP(contents)
                packet.handle(session)
                val told = packet.items[2]
                assertTrue(ItemRules.same(menu[2], told), "$protocol: ${menu[2]?.components}, ${told?.components}")
            }

            fun take() {
                val items = ArrayList<ViaItem?>()
                val actions = ArrayList<Int>()
                ContainerClicks.click(menu, 2, 0, mode)
                session.clicks(pipe, items, actions)
                assertEquals(items.single()?.let { Triple(it.identifier(), it.amount(), it.tag()) }, Triple(written, 1, tag), "$protocol $mode")
                session.answer(pipe, actions.single(), accepted = false)
                menu.floating = null
            }
            menu.setItem(0, session.registries.stack("emerald").copy(count = 3))
            take()
            resync()
            take()
            resync()
            take()
        }
    }

    /** The server's id of [item]. */
    private fun PlaySession.probe(pipe: Pipe, item: String): Int {
        val probe = ContainerTestUtil.createChest(this)
        probe.setItem(0, registries.stack(item))
        ContainerClicks.click(probe, 0, 0, Container.PICKUP)
        probe.floating = null
        return clicks(pipe).single()[2]!!
    }

    /** The recipes a server speaking [protocol] gets on joining, after the last step of the translation. */
    private fun PlaySession.join(protocol: Int) {
        val pipe = pipe(protocol)
        val buffer = Unpooled.buffer()
        buffer.writeInt(1) // entity
        buffer.writeByte(0) // game mode
        buffer.writeInt(0) // dimension
        buffer.writeByte(1) // difficulty
        buffer.writeByte(20) // players
        Types.STRING.write(buffer, "default")
        buffer.writeBoolean(false)
        val login = Via.getManager().protocolManager.getProtocol(Protocol1_11_1To1_12::class.java)!!
        login.transform(Direction.CLIENTBOUND, State.PLAY, PacketWrapper.create(ClientboundPackets1_9_3.LOGIN, buffer, pipe.user))
        pipe.channel.runPendingTasks()
        for (data in pipe.received) {
            val packet = PlayInByteBuffer(data, this)
            if (release.s2c[ProtocolStates.PLAY, packet.readVarInt()]?.let { it === DefaultPackets.S2C[ProtocolStates.PLAY]!!["update_recipes"] } == true) RecipesS2CP(packet).handle(this)
        }
    }

    /** Measured on 1.19.4: with its experiments on, the server hands out what they bring. */
    fun `the experiments of a server before 1_20_2 wait for their turn between two packets`() {
        val session = session(762)
        val connection = NetworkConnection(ServerAddress("127.0.0.1", 25565), false, serverProtocol = 762)
        val pipe = pipe(762, NettyClient(connection, session))
        connection.state = ProtocolStates.PLAY
        val old = setOf(minecraft("vanilla"))
        val all = setOf(minecraft("vanilla"), minecraft("update_1_20"), minecraft("bundle"))
        val seen = LinkedBlockingQueue<Set<ResourceLocation>>()
        val look = QueuedS2CP<S2CPacket>(DefaultPackets.S2C[ProtocolStates.PLAY]!!["set_time"]!!, object : PlayS2CPacket {
            override fun handle(session: PlaySession) {
                seen += session.features
            }

            override fun log(reducedLog: Boolean) = Unit
        })
        val buffer = Unpooled.buffer()
        Types.VAR_INT.writePrimitive(buffer, ClientboundPackets1_19_4.UPDATE_ENABLED_FEATURES.id)
        Types.STRING_ARRAY.write(buffer, all.map(ResourceLocation::toString).toTypedArray())

        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val frame = thread { session.ticker.exclusive { started.countDown(); release.await(10, TimeUnit.SECONDS) } }
        try {
            assertTrue(started.await(10, TimeUnit.SECONDS))
            pipe.channel.writeInbound(look, ByteBufUtil.getBytes(buffer).message(), look)
            assertEquals(session.features, old)
            assertNull(seen.poll())
        } finally {
            release.countDown()
            frame.join(10_000)
        }
        assertEquals(List(2) { seen.poll(10, TimeUnit.SECONDS) }, listOf(old, all))
        assertNull(session.error)
    }

    /** The translation keeps them back until the client's answer passes it; the world may still load then. */
    fun `experiments that arrive while the world is prepared are applied behind it`() {
        val session = session(762)
        val connection = NetworkConnection(ServerAddress("127.0.0.1", 25565), false, serverProtocol = 762)
        val client = NettyClient(connection, session)
        val pipe = pipe(762, client)
        pipe.channel.pipeline().addFirst(LengthDecoder.NAME, ChannelInboundHandlerAdapter())
        connection.state = ProtocolStates.CONFIGURATION
        val hold = ConfigurationHold(client, pipe.channel, 60_000L, Long.MAX_VALUE) { connection.state = ProtocolStates.PLAY }
        val packet = PacketWrapper.create(ClientboundPackets1_19_4.UPDATE_ENABLED_FEATURES, Unpooled.buffer().also { Types.STRING_ARRAY.write(it, arrayOf("minecraft:vanilla", "minecraft:bundle")) }, pipe.user)
        packet.send(Protocol1_20To1_20_2::class.java, false)
        assertEquals(session.features, setOf(minecraft("vanilla")))
        hold.release()
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (session.features.size < 2 && System.nanoTime() < end) Thread.sleep(1)
        assertEquals(session.features, setOf(minecraft("vanilla"), minecraft("bundle")))
        assertNull(session.error)
    }

    /** Measured on 1.8.9, 1.11.2, 1.12.2, 1.14.4, 1.15.2 and 1.16.5. */
    fun `a shift-click goes into the crafting grid since 1_15`() {
        for (protocol in listOf(47, 316, 340, 404, 498, 578, 754)) for ((slot, other) in listOf(37 to 10, 10 to 37)) {
            val menu = session(protocol).menu(slot to ("oak_planks" to 40))
            ContainerClicks.click(menu, slot, 0, Container.QUICK_MOVE)
            assertNull(menu[slot])
            assertEquals(menu.show(if (protocol < 573) other else 1), "oak_planks" to 40, "$protocol, $slot")
        }
    }

    /** Measured by shift-clicking every item into a furnace on 1.8.9 and 1.11.2. */
    fun `a shift-click goes into the furnace when the server's own recipes take the item`() {
        for ((protocol, melted) in listOf(47 to listOf("iron_ore", "sand", "beef"), 316 to listOf("iron_ore", "sand", "beef", "iron_pickaxe", "chainmail_boots"))) {
            val session = session(protocol)
            session.join(protocol)
            for (item in listOf("iron_ore", "sand", "beef", "iron_pickaxe", "chainmail_boots", "white_terracotta", "stone_pickaxe")) {
                val furnace = ContainerTestUtil.createFurnace(session)
                furnace.setItem(3, session.registries.stack(item))
                ContainerClicks.click(furnace, 3, 0, Container.QUICK_MOVE)
                assertEquals((0 until furnace.slots.size).single { furnace[it] != null }, if (item in melted) 0 else 30, "$item, $protocol")
                for (slot in 0 until furnace.slots.size) furnace.setItem(slot, null) // the inventory is the session's
            }
        }
    }
}
