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

package org.libreblock.protocol.via

import com.viaversion.nbt.stringified.SNBT
import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.minecraft.item.DataItem
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.api.type.Types
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.configuration.RegistriesS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemsS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import java.util.UUID
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/**
 * A server before 1.13 speaking [protocol], this client and an open crafting table between them; with a [size] of 4 it is the player's own inventory.
 * Items are the server's own, "id:damage count tag".
 */
internal class OldTable(val protocol: Int, size: Int = 9, creative: Boolean = true) {
    private val release = Versions["26.4"]!!
    val session: PlaySession = CreativeTestUtil.session()
    private val received = ArrayList<ByteArray>()
    private val channel = EmbeddedChannel()
    private val types by lazy {
        Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, ProtocolVersion.getProtocol(VersionType.RELEASE, protocol))!!.asReversed().mapNotNull { it.protocol().packetTypesProvider }
    }
    val menu: Container
    val cells = 1..size

    init {
        ViaTranslation.prepare(protocol)
        (session.connection as TestNetwork).let {
            it.serverProtocol = protocol
            it.known = channel::writeOutbound
        }
        menu = if (size == 4) session.player.items.inventory else {
            CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 1).also { session.player.items.containers[1] = it }
        }
        session.player.items.opened = menu
        channel.pipeline().addLast(PacketDecoder.NAME, Receiver(received))
        channel.pipeline().addLast(PacketEncoder.NAME, ChannelOutboundHandlerAdapter())
        val user: UserConnection = ViaTranslation.inject(channel, protocol, null)
        val handshake = OutByteBuffer()
        handshake.writeVarInt(0)
        HandshakeC2SP("127.0.0.1", 25565, HandshakeC2SP.Actions.PLAY, release.protocolId).write(handshake)
        channel.writeOutbound(ArbitraryByteArray(handshake.toArray()))
        join()
        (session.connection as TestNetwork).translation = user
        session.player.abilities = Abilities(infiniteMaterials = creative)
    }

    /** The translation keeps every connection that logged in, so it must not lead to the session. */
    private class Receiver(private val received: MutableList<ByteArray>) : ChannelInboundHandlerAdapter() {
        override fun channelRead(context: ChannelHandlerContext, message: Any) {
            message as ArbitraryByteArray
            received += message.array.copyOfRange(message.offset, message.offset + message.size)
        }
    }

    /** The translation learns the registries from it. */
    private fun join() {
        send(ProtocolStates.LOGIN, "hello") {
            writeString("Tester")
            writeUUID(UUID(0L, 1L))
        }
        receive(LOGIN_SUCCESS) {
            Types.STRING.write(this, UUID(0L, 1L).toString())
            Types.STRING.write(this, "Tester")
        }
        send(ProtocolStates.LOGIN, "login_acknowledged")
        receive("LOGIN") {
            writeInt(1) // entity
            writeByte(0) // game mode
            if (protocol < 108) writeByte(0) else writeInt(0) // dimension
            writeByte(1) // difficulty
            writeByte(20) // players
            Types.STRING.write(this, "default")
            writeBoolean(false)
        }
        send(ProtocolStates.CONFIGURATION, "finish_configuration")
        val registries = SyncedRegistryCollector()
        for (data in received) {
            val packet = PlayInByteBuffer(data, session)
            if (release.s2c[ProtocolStates.CONFIGURATION, packet.readVarInt()] !== DefaultPackets.S2C[ProtocolStates.CONFIGURATION]!!["registry_data"]) continue
            RegistriesS2CP(packet).let { registries.addEntries(it.registry, it.entries) }
        }
        registries.finish(session.registries, session.tags, KnownPackRepository.EMPTY, emptySet(), strict = false)
        received.clear()
        while (channel.readOutbound<Any>() != null) continue
    }

    private fun send(state: ProtocolStates, type: String, write: OutByteBuffer.() -> Unit = {}) {
        val buffer = OutByteBuffer()
        buffer.writeVarInt(release.c2s[state, DefaultPackets.C2S[state]!![type]!!])
        buffer.write()
        channel.writeOutbound(ArbitraryByteArray(buffer.toArray()))
    }

    private fun receive(packet: String, write: ByteBuf.() -> Unit) = receive(types.firstNotNullOf { it.unmappedClientboundPacketTypes()[State.PLAY] }.typeByName(packet)!!.id, write)

    private fun receive(id: Int, write: ByteBuf.() -> Unit) {
        val buffer = Unpooled.buffer()
        Types.VAR_INT.writePrimitive(buffer, id)
        buffer.write()
        channel.writeInbound(ArbitraryByteArray(ByteBufUtil.getBytes(buffer)))
        channel.runPendingTasks()
    }

    /** [item] as this client gets it from the server. */
    fun arrive(item: ViaItem?): ItemStack? {
        receive("CONTAINER_SET_SLOT") {
            writeByte(1)
            writeShort(0)
            Types.ITEM1_8.write(this, item)
        }
        val read = PlayInByteBuffer(received.last(), session)
        assertEquals(release.s2c[ProtocolStates.PLAY, read.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!!["container_set_slot"])
        received.clear()
        return ContainerItemS2CP(read).stack
    }

    fun put(vararg items: String?) {
        for (cell in cells) menu.setItem(cell, arrive(item(items.getOrNull(cell - 1))))
    }

    /** The items the server is told to have been clicked. */
    fun named(): List<ViaItem?> {
        val items = ArrayList<ViaItem?>()
        while (true) {
            val packet = (session.connection as TestNetwork).take() ?: break
            if (packet !is ContainerClickC2SP) continue
            val buffer = PlayOutByteBuffer(session)
            buffer.writeVarInt(release.c2s[ProtocolStates.PLAY, DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]])
            packet.write(buffer)
            channel.writeAndFlush(ArbitraryByteArray(buffer.toArray())).cause()?.let { throw it }
            val sent = channel.readOutbound<ArbitraryByteArray>()
            val read = Unpooled.wrappedBuffer(sent.array, sent.offset, sent.size)
            Types.VAR_INT.readPrimitive(read) // packet
            read.skipBytes(6) // container, slot, button, number
            Types.VAR_INT.readPrimitive(read) // mode
            items += Types.ITEM1_8.read(read)
            assertEquals(read.readableBytes(), 0)
        }
        return items
    }

    fun check(grid: List<String?>, result: String?) {
        put(*grid.toTypedArray())
        val wanted = item(result)
        val shown = menu[0]
        val about = "$protocol: $grid"
        if (shown != null) { // before the server tells the item, which would make it known
            ContainerClicks.click(menu, 0, 0, Container.PICKUP)
            val clicked = named()
            assertEquals(clicked.size, 1, about)
            assertEquals(clicked, listOf(wanted), about)
            menu.floating = null
        }
        val told = arrive(wanted)
        assertEquals(shown?.count, told?.count, about)
        assertTrue(ItemRules.same(shown, told), "$about shows $shown ${shown?.components}, the server tells ${told?.components}")
    }

    /** All contents of the window at once, by slot. */
    fun contents(vararg items: Pair<Int, String>) {
        receive("CONTAINER_SET_CONTENT") {
            writeByte(menu.id)
            Types.ITEM1_8_SHORT_ARRAY.write(this, arrayOfNulls<ViaItem>(menu.slots.size).also { for ((slot, item) in items) it[slot] = item(item) })
        }
        val read = PlayInByteBuffer(received.last(), session)
        assertEquals(release.s2c[ProtocolStates.PLAY, read.readVarInt()], DefaultPackets.S2C[ProtocolStates.PLAY]!!["container_set_content"])
        received.clear()
        ContainerItemsS2CP(read).handle(session)
    }

    /** The server tells [slot] alone. */
    fun tell(slot: Int, item: String?) = menu.setItem(slot, arrive(item(item)))

    /** The server's item for [stack]. */
    fun own(stack: ItemStack?): ViaItem? = stack?.let { ItemTranslation.of(protocol).toServer(it, session).apply { setAmount(it.count) } }

    /** Clicks [slot] and checks what it [names]. */
    fun click(slot: Int, button: Int = 0, mode: Int = Container.PICKUP, names: String?) {
        ContainerClicks.click(menu, slot, button, mode)
        assertEquals(named(), listOf(item(names)), "$protocol: the item named for $slot $button $mode")
    }

    /** What the slots show, and -1 for the cursor; null is an empty one. */
    fun shows(vararg items: Pair<Int, String?>) {
        for ((slot, item) in items) assertEquals(own(if (slot == CURSOR) menu.floating else menu[slot]), item(item), "$protocol: slot $slot")
    }

    /** Fills every slot of the player but the [free] ones with dirt. */
    fun full(vararg free: Int) {
        for (slot in menu.playerStart until menu.playerStart + 36) if (slot !in free && menu[slot] == null) tell(slot, "3 64")
    }

    companion object {
        const val CURSOR = -1
        private const val LOGIN_SUCCESS = 2

        private val SHORT = mapOf(
            "{STAR}" to "{Explosion:{Type:1b,Colors:[I;255,1],Flicker:1b,Trail:1b,FadeColors:[I;5]}}",
            "{BANNER}" to "{BlockEntityTag:{Base:1,Patterns:[{Pattern:\"bs\",Color:4}]}}",
            "BOOK" to "pages:[\"\\\"a\\\"\",\"\\\"b\\\"\"],title:\"t\",author:\"x\"",
        )
        private val ITEM = "(\\d+)(?::(\\d+))?(?: (-?\\d+))?(?: (\\{.*\\}))?".toRegex()

        fun item(text: String?): ViaItem? {
            var long = text ?: return null
            for ((short, tag) in SHORT) long = long.replace(short, tag)
            val (id, damage, count, tag) = ITEM.matchEntire(long)!!.destructured
            return DataItem(id.toInt(), (count.toIntOrNull() ?: 1).toByte(), (damage.toIntOrNull() ?: 0).toShort(), if (tag.isEmpty()) null else SNBT.deserializeCompoundTag(tag))
        }
    }
}
