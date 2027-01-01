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
import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.minecraft.item.DataItem
import com.viaversion.viaversion.api.protocol.packet.Direction
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.type.Types
import com.viaversion.viaversion.protocols.v1_11_1to1_12.Protocol1_11_1To1_12
import com.viaversion.viaversion.protocols.v1_16_1to1_16_2.packet.ClientboundPackets1_16_2
import com.viaversion.viaversion.protocols.v1_19_3to1_19_4.packet.ClientboundPackets1_19_4
import com.viaversion.viaversion.protocols.v1_20to1_20_2.Protocol1_20To1_20_2
import com.viaversion.viaversion.protocols.v1_9_1to1_9_3.packet.ClientboundPackets1_9_3
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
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
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CartographyMenu
import org.libreblock.data.container.types.CraftingMenu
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
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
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
                    writeByte(0)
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
            val item = (if (connection.serverProtocol < 393) Types.ITEM1_8 else Types.ITEM1_13_2).read(read) // 1.13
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
        Types.VAR_INT.writePrimitive(buffer, ClientboundPackets1_16_2.CONTAINER_ACK.id)
        buffer.writeByte(container)
        buffer.writeShort(action)
        buffer.writeBoolean(accepted)
        val before = pipe.queued.size
        pipe.channel.writeInbound(ByteBufUtil.getBytes(buffer).message())
        for (queued in pipe.queued.drop(before)) (queued.packet as PlayS2CPacket).handle(this)
    }

    /** Measured on 1.12.2 and 1.16.5: a click on the result of the grid before is refused, and the clicks behind it are lost. */
    fun `a result is gone while the grid does not make it`() {
        for (protocol in listOf(340, 754)) {
            val session = session(protocol)
            val menu = session.menu(1 to ("oak_planks" to 3), 2 to ("oak_planks" to 3), 4 to ("oak_planks" to 3), 5 to ("oak_planks" to 3), 38 to ("dirt" to 7), result = "crafting_table" to 1)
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

    /** Measured on 1.12.2 and 1.16.5 with 0 and 300 ms: both clicks have to name the four planks. */
    fun `results are taken by clicks in a row`() {
        for (protocol in listOf(340, 754)) {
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
        val session = session(754)
        val pipe = pipe(754)
        val menu = session.menu(1 to ("oak_log" to 2), result = "oak_planks" to 4)
        repeat(3) { ContainerClicks.click(menu, 0, 0, Container.PICKUP) }
        val action = session.actions(pipe).first()
        val received = pipe.received.size
        session.answer(pipe, action, accepted = false)
        val ping = PlayInByteBuffer(pipe.received[received], session)
        assertEquals(release.s2c[ProtocolStates.PLAY, ping.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!!["ping"])
        assertEquals(ping.readInt(), (1 shl 30) or (1 shl 16) or action)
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
            val session = session(340)
            val inventory = session.ownGrid()
            session.tell(inventory, "oak_button")
            assertNull(inventory[0], name)
            way(session)
            session.player.items.opened = inventory
            assertNull(inventory[0], name)
            session.tell(inventory, "oak_planks", 4)
            assertEquals(inventory.show(), "oak_planks" to 4, name)
        }
    }

    fun `a late answer does not show the result of another grid`() {
        val session = session(340)
        val pipe = pipe(340)
        val inventory = session.ownGrid()
        val late = session.actions(pipe)
        inventory.close()
        session.player.items.opened = inventory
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

    fun `a server that never answers shows its result after a while`() {
        val session = session(340)
        val menu = session.menu(37 to ("oak_log" to 2))
        ContainerClicks.click(menu, 37, 0, Container.PICKUP)
        ContainerClicks.click(menu, 1, 0, Container.PICKUP)
        session.tell(menu, "oak_planks", 4)
        repeat(ToldResult.MAX_WAIT - 1) { menu.tickWaiting() }
        assertNull(menu[0])
        menu.tickWaiting()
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
        val session = session(340)
        val pipe = pipe(340)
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

    /** Measured: the result is only told with the contents behind a refusal, so the first click is refused; keys would be accepted without a word. */
    fun `servers before 1_12 tell the result once and it is named from then on`() {
        val session = session(47)
        val menu = session.menu(1 to ("oak_log" to 5))
        ContainerClicks.click(menu, 0, 4, Container.SWAP)
        ContainerClicks.click(menu, 0, 0, Container.THROW)
        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        assertEquals(session.clicks(pipe(47)), listOf(listOf(0, 0, null, null)))
        val contents = arrayOfNulls<ItemStack>(46)
        contents[0] = session.registries.stack("oak_planks").copy(count = 4)
        contents[1] = session.registries.stack("oak_log").copy(count = 4)
        menu.setItems(contents)
        menu.floating = contents[0]
        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        ContainerClicks.click(menu, 40, 0, Container.PICKUP)
        ContainerClicks.click(menu, 0, 0, Container.QUICK_MOVE)
        assertEquals(session.clicks(pipe(47)).map { it[1] to it[3] }, listOf(0 to 4, 0 to null, 1 to 4))
        assertEquals(menu.show(40), "oak_planks" to 20)
        assertNull(menu[0])
        assertNull(menu[1])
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
