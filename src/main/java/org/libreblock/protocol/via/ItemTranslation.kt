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

import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.data.entity.EntityTracker
import com.viaversion.viaversion.api.data.item.ItemHasher
import com.viaversion.viaversion.api.protocol.Protocol
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.api.type.Type
import com.viaversion.viaversion.connection.UserConnectionImpl
import com.viaversion.viaversion.protocol.ProtocolPipelineImpl
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.SlotCodec
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import java.util.concurrent.ConcurrentHashMap
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/** The way of an item between this client and a server of [version], beside any connection. */
internal class ItemTranslation private constructor(val version: ProtocolVersion) {
    val path = Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, version)!!.map { it.protocol() }
    private val user = UserConnectionImpl(null, true)
    private val here = type(path.first())
    private var learned = false

    init {
        user.protocolInfo.setProtocolVersion(ViaTranslation.CLIENT)
        user.protocolInfo.setServerProtocolVersion(version)
        ProtocolPipelineImpl(user).add(path)
    }

    /** The registries come with a join; they are the same on every server of a release. */
    @Synchronized
    fun learn(joined: UserConnection) {
        if (learned) return
        for (step in path) {
            val from = joined.getEntityTracker<EntityTracker>(step.javaClass) ?: continue
            val to = user.getEntityTracker<EntityTracker>(step.javaClass) ?: continue
            for (registry in SyncedRegistries.IDS) {
                to.addRegistryKeys(registry.path, from.registryKeys(registry.path) ?: continue)
                learned = true
            }
        }
    }

    @Synchronized
    fun toServer(item: ViaItem, steps: List<Protocol<*, *, *, *>> = path): ViaItem {
        var translated = item
        for (step in steps) translated = step.itemRewriter?.handleItemToServer(user, translated) ?: continue
        return translated
    }

    /** What the server of [session] reads of [stack]. */
    fun toServer(stack: ItemStack, session: PlaySession): ViaItem {
        val written = PlayOutByteBuffer(session).apply { writeItemStack(stack.counted(maxOf(stack.count, 1))) }.toArray()
        val item = toServer(here.read(Unpooled.wrappedBuffer(written)))
        KeptItems.restore(item, session.connection.translation)
        if (stack.count < 1) item.setAmount(stack.count)
        return item
    }

    /** As the server's own would arrive, notes of the translation included; [steps] are those left to go. */
    @Synchronized
    fun toClient(item: ViaItem, steps: List<Protocol<*, *, *, *>> = path) = translate(user, item, steps)

    fun write(item: ViaItem): ByteArray = ByteBufUtil.getBytes(Unpooled.buffer().also { here.write(it, item) })

    /** An [item] of the server of [session] that this client works out itself. */
    fun arrive(item: ViaItem, session: PlaySession): ItemStack? {
        session.connection.know(item)
        return read(session, kept(item, session))
    }

    private fun kept(item: ViaItem, session: PlaySession) = write(toClient(item.copy().also { KeptItems.keep(it, session.connection.translation) }))

    /** The result of an offer as the same item in a slot arrives. */
    private fun offer(stack: ItemStack, session: PlaySession): ItemStack? {
        val item = KeptItems.offered(stack, version) ?: return stack
        session.connection.translation?.let(::learn)
        return arrive(item, session)
    }

    /** A [stack] without items as it travels, see [KeptItems]. */
    private fun pack(stack: ItemStack, session: PlaySession): ItemStack {
        val packed = kept(toServer(stack, session), session)
        return SlotCodec.readPacked(PlayInByteBuffer(ArbitraryByteArray(0, packed.size, packed), session), false)!!
    }

    /** The stack without items behind [packed], with the same components as one that has some. */
    private fun unpack(packed: ItemStack, session: PlaySession): ItemStack? {
        val item = toServer(packed, session)
        val count = item.amount()
        return read(session, kept(item.copy().apply { setAmount(1) }, session))?.counted(count)
    }

    companion object {
        private val translations = ConcurrentHashMap<ProtocolVersion, ItemTranslation>()

        fun of(version: ProtocolVersion) = translations.computeIfAbsent(version, ::ItemTranslation)
        fun of(protocol: Int) = of(ProtocolVersion.getProtocol(VersionType.RELEASE, protocol))

        @Suppress("UNCHECKED_CAST")
        private fun type(protocol: Protocol<*, *, *, *>) = protocol.itemRewriter!!.mappedItemType() as Type<ViaItem>

        fun read(session: PlaySession, stack: ByteArray) = PlayInByteBuffer(ArbitraryByteArray(0, stack.size, stack), session).readItemStack()

        private fun translate(user: UserConnection, item: ViaItem, steps: List<Protocol<*, *, *, *>>): ViaItem {
            val hashers = ArrayList<ItemHasher>()
            for (step in steps) {
                val hasher: ItemHasher = user.getItemHasher(step.javaClass) ?: continue
                if (!hasher.isProcessingClientboundInventoryPacket) hashers += hasher
            }
            for (hasher in hashers) hasher.isProcessingClientboundInventoryPacket = true // else the notes are missing
            try {
                var translated = item.copy()
                for (step in steps.asReversed()) translated = step.itemRewriter?.handleItemToClient(user, translated) ?: continue
                return translated
            } finally {
                for (hasher in hashers) hasher.isProcessingClientboundInventoryPacket = false
            }
        }

        /** As [stack] travels; none without items but to servers that have such stacks. */
        fun pack(stack: ItemStack, session: PlaySession): ItemStack? = when {
            stack.count > 0 -> stack
            ViaTranslation.countsNothing(session.connection) -> of(session.connection.serverProtocol).pack(stack, session)
            else -> null
        }

        fun unpack(stack: ItemStack, session: PlaySession) = if (KeptItems.packed(stack)) of(session.connection.serverProtocol).unpack(stack, session) else stack

        /** The result of a trade offer: the translation leaves its own notes out of it, so it is made again from the server's item that came along. */
        fun offered(stack: ItemStack, session: PlaySession) = if (ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) of(session.connection.serverProtocol).offer(stack, session) else stack

        /** Clicks name only hashes: the translation of [user] has to see an [item] of its server once to know them. */
        fun know(user: UserConnection, item: ViaItem) {
            val path = translations[user.protocolInfo.serverProtocolVersion()]?.path ?: return
            translate(user, item.copy().also { KeptItems.keep(it, user) }, path)
        }
    }
}
