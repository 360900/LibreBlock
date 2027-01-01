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

import com.viaversion.nbt.tag.ByteArrayTag
import com.viaversion.nbt.tag.CompoundTag
import com.viaversion.nbt.tag.IntArrayTag
import com.viaversion.nbt.tag.ListTag
import com.viaversion.nbt.tag.LongArrayTag
import com.viaversion.nbt.tag.StringTag
import com.viaversion.nbt.tag.Tag
import com.viaversion.viaversion.api.connection.StorableObject
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.protocol.AbstractProtocol
import com.viaversion.viaversion.api.protocol.Protocol
import com.viaversion.viaversion.api.protocol.packet.ClientboundPacketType
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper
import com.viaversion.viaversion.api.protocol.packet.ServerboundPacketType
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler
import com.viaversion.viaversion.api.protocol.remapper.PacketHandlers
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.type.Type
import com.viaversion.viaversion.api.type.Types
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.random.Random
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/**
 * Keeps what the translation does not bring back as it was beside the translated item: the text of book pages, banners, the effects of potions and a tag without anything in it.
 * Servers before 1.17 refuse a click that names another item.
 * It is the step next to the server of [version], after the [path] of the translation: what differs goes along as a note in the item's tag, like the notes of the translation. Only the connection it came from reads it.
 * Servers before 1.9 also have stacks with no or less than no items in them, which the translation would drop: the client gets them as one item with the count in a note.
 */
internal class KeptItems(version: ProtocolVersion, path: Collection<Protocol<*, *, *, *>>) : AbstractProtocol<ClientboundPacketType, ClientboundPacketType, ServerboundPacketType, ServerboundPacketType>() {

    /** What a connection keeps: its number, and the notes of the items seen last. */
    class Connection(version: ProtocolVersion, private val user: UserConnection) : StorableObject {
        val countsNothing = version.olderThan(ProtocolVersion.v1_9)
        val id = Random.nextLong()
        private val translation by lazy { ItemTranslation.of(version) }
        private val notes = LinkedHashMap<ViaItem, Note>(16, 0.75f, true)
        private var bytes = 0L

        @Synchronized
        fun note(item: ViaItem): CompoundTag {
            val key = item.copy().apply { setAmount(1) }
            notes[key]?.let { return it.tag }
            val tag = create(item)
            val note = Note(tag, bytes(key.tag()) + bytes(tag))
            notes[key] = note
            bytes += note.bytes
            while (notes.size > NOTES || bytes > BYTES) bytes -= notes.remove(notes.keys.first())!!.bytes
            return tag
        }

        private fun create(item: ViaItem): CompoundTag {
            val plain = item.copy().apply { setAmount(1) }
            translation.learn(user)
            val back = translation.toServer(translation.toClient(plain))
            return CompoundTag().apply {
                putLong(CONNECTION, id)
                put(FIELDS, differences(plain.tag() ?: CompoundTag(), back.tag() ?: CompoundTag()))
                if (plain.data() != back.data()) put(DAMAGE, CompoundTag().apply { putShort(OWN, plain.data()); putShort(BACK, back.data()) })
                if (plain.tag()!!.isEmpty) putBoolean(EMPTY, true)
            }
        }
    }

    private class Note(val tag: CompoundTag, val bytes: Long)

    init {
        val types = path.reversed().mapNotNull { it.packetTypesProvider } // some releases change no packet and have none
        val sent = types.firstNotNullOf { it.unmappedClientboundPacketTypes()[State.PLAY] }
        val read = types.firstNotNullOf { it.mappedServerboundPacketTypes()[State.PLAY] }
        fun clientbound(name: String, handler: PacketHandler) = sent.typeByName(name)!!.id.let { registerClientbound(State.PLAY, it, it, handler, false) }
        fun serverbound(name: String, handler: PacketHandler) = read.typeByName(name)!!.id.let { registerServerbound(State.PLAY, it, it, handler, false) }
        val (item, items) = types(version)
        val counts = version.olderThan(ProtocolVersion.v1_9)
        fun none(stack: ViaItem?) = !counts && stack != null && stack.amount() <= 0 // the translation would make it one
        clientbound("CONTAINER_SET_CONTENT") { packet ->
            packet.passthrough(Types.UNSIGNED_BYTE) // container
            val stacks = packet.passthrough(items)
            for ((slot, stack) in stacks.withIndex()) if (none(stack)) stacks[slot] = null else keep(stack, packet.user())
        }
        clientbound("CONTAINER_SET_SLOT") { packet ->
            packet.passthrough(Types.BYTE) // container
            packet.passthrough(Types.SHORT) // slot
            val stack = packet.read(item)
            packet.write(item, stack.takeIf { !none(it) }.also { keep(it, packet.user()) })
        }
        if (counts) clientbound("SET_EQUIPPED_ITEM") { packet ->
            packet.passthrough(Types.VAR_INT) // entity
            packet.passthrough(Types.SHORT) // slot
            keep(packet.passthrough(item), packet.user())
        }
        fun offers(packet: PacketWrapper) {
            repeat(packet.passthrough(Types.UNSIGNED_BYTE).toInt()) {
                packet.passthrough(item) // first cost
                val result = packet.read(item)
                packet.write(item, if (result == null || none(result)) result else offer(result, item))
                if (packet.passthrough(Types.BOOLEAN)) packet.passthrough(item) // second cost
                packet.passthrough(Types.BOOLEAN) // out of stock
                repeat(2) { packet.passthrough(Types.INT) } // uses and how many there are at most
                if (version.olderThan(ProtocolVersion.v1_14)) return@repeat
                repeat(2) { packet.passthrough(Types.INT) } // experience and special price
                packet.passthrough(Types.FLOAT) // price multiplier
                if (version.newerThanOrEqualTo(ProtocolVersion.v1_14_4)) packet.passthrough(Types.INT) // demand
            }
        }
        if (version.olderThan(ProtocolVersion.v1_14)) clientbound("CUSTOM_PAYLOAD") { packet ->
            if (packet.passthrough(Types.STRING) !in OFFER_CHANNELS) return@clientbound
            PacketHandlers.softFailing(packet) {
                packet.passthrough(Types.INT) // container
                offers(packet)
            }
        } else clientbound("MERCHANT_OFFERS") { packet ->
            packet.passthrough(Types.VAR_INT) // container
            offers(packet)
        }
        serverbound("CONTAINER_CLICK") { packet ->
            packet.passthrough(Types.BYTE) // container
            packet.passthrough(Types.SHORT) // slot
            packet.passthrough(Types.BYTE) // button
            packet.passthrough(Types.SHORT) // number
            if (counts) packet.passthrough(Types.BYTE) else packet.passthrough(Types.VAR_INT) // mode
            restore(packet.passthrough(item), packet.user())
        }
        serverbound("SET_CREATIVE_MODE_SLOT") { packet ->
            packet.passthrough(Types.SHORT) // slot
            restore(packet.passthrough(item), packet.user())
        }
    }

    companion object {
        private const val NOTE = ViaTranslation.NOTE + "own"
        private const val CONNECTION = "connection"
        private const val FIELDS = "fields"
        private const val DAMAGE = "damage"
        private const val EMPTY = "empty"

        /** A field that differs: what it holds, and the hash of what the translation makes of it; or what differs inside. */
        private const val OWN = "own"
        private const val BACK = "back"
        private const val INSIDE = "in"

        /** More than a large chest and the inventory hold: whatever is not noted is translated again. */
        private const val NOTES = 128

        /** About what the tags of them may take in memory, several times that of as many usual books. */
        private const val BYTES = 8L shl 20
        private val BANNER = arrayOf("Base", "Patterns")
        private val CUSTOM_DATA = minecraft("custom_data")

        /** The count of a stack without items. */
        private const val COUNT = ViaTranslation.NOTE + "count"

        /** Whether [stack] stands for one without items. */
        fun packed(stack: ItemStack) = (stack.components.added[CUSTOM_DATA] as? Map<*, *>)?.containsKey(COUNT) == true

        /** The item of the server itself, in the result of an offer. */
        private const val OFFER = ViaTranslation.NOTE + "offer"

        /** Before 1.13 and since. */
        private val OFFER_CHANNELS = setOf("MC|TrList", "minecraft:trader_list", "trader_list")

        /** How a server of [version] writes an item and a list of them. */
        private fun types(version: ProtocolVersion): Pair<Type<ViaItem>, Type<Array<ViaItem?>>> = when {
            version.olderThan(ProtocolVersion.v1_13) -> Types.ITEM1_8 to Types.ITEM1_8_SHORT_ARRAY
            version.olderThan(ProtocolVersion.v1_13_2) -> Types.ITEM1_13 to Types.ITEM1_13_SHORT_ARRAY
            else -> Types.ITEM1_13_2 to Types.ITEM1_13_2_SHORT_ARRAY
        }

        /** Stands for [item] in an offer until [offered] reads it again. */
        private fun offer(item: ViaItem, type: Type<ViaItem>): ViaItem {
            val own = ByteBufUtil.getBytes(Unpooled.buffer().also { type.write(it, item) })
            return item.copy().apply {
                setAmount(1)
                setTag(CompoundTag().apply { put(OFFER, ByteArrayTag(own)) })
            }
        }

        /** The item of the server of [version] that [stack] stands for, null without one. */
        fun offered(stack: ItemStack, version: ProtocolVersion): ViaItem? {
            val own = (stack.components.added[CUSTOM_DATA] as? Map<*, *>)?.get(OFFER) as? ByteArray ?: return null
            return types(version).first.read(Unpooled.wrappedBuffer(own))
        }

        /** About what [tag] takes in memory, which for many small ones is far more than on the wire. */
        private fun bytes(tag: Tag?): Long = when (tag) {
            null -> 0L
            is CompoundTag -> 64L + tag.keySet().sumOf { 96L + 2 * it.length + bytes(tag[it] as Tag?) }
            is ListTag<*> -> 48L + tag.sumOf { 8L + bytes(it) }
            is StringTag -> 64L + 2 * tag.value.length
            is ByteArrayTag -> 32L + tag.value.size
            is IntArrayTag -> 32L + 4L * tag.value.size
            is LongArrayTag -> 32L + 8L * tag.value.size
            else -> 24L
        }

        private fun changes(tag: CompoundTag): Boolean {
            if (tag.isEmpty || tag.contains("pages") || tag.contains("CustomPotionEffects")) return true
            val entity = tag.getCompoundTag("BlockEntityTag") ?: return false
            return BANNER.any(entity::contains)
        }

        private fun differences(own: CompoundTag, back: CompoundTag): CompoundTag {
            val fields = CompoundTag()
            for (key in own.keySet() + back.keySet()) {
                val mine: Tag? = own[key]
                val theirs: Tag? = back[key]
                if (mine == theirs) continue
                val field = CompoundTag()
                fields.put(key, field)
                if (mine is CompoundTag && theirs is CompoundTag) {
                    field.put(INSIDE, differences(mine, theirs))
                    continue
                }
                if (mine != null) field.put(OWN, mine.copy())
                if (theirs != null) field.putInt(BACK, theirs.hashCode())
            }
            return fields
        }

        /** Takes [fields] of [tag] back, but for those that are no longer what the translation made of them. */
        private fun restore(tag: CompoundTag, fields: CompoundTag) {
            for (key in fields.keySet()) {
                val field = fields.getCompoundTag(key) ?: continue
                val now: Tag? = tag[key]
                val inside = field.getCompoundTag(INSIDE)
                if (inside != null) {
                    (now as? CompoundTag)?.let { restore(it, inside) }
                    continue
                }
                if (now?.hashCode() != field.getNumberTag(BACK)?.asInt()) continue
                val own: Tag? = field[OWN]
                if (own == null) tag.remove(key) else tag.put(key, own.copy())
            }
        }

        /** An item of the server on its way to this client. */
        fun keep(item: ViaItem?, user: UserConnection?) {
            if (item == null) return
            val connection = user?.get(Connection::class.java) ?: return
            val tag: CompoundTag? = item.tag()
            val note = if (tag != null && changes(tag)) connection.note(item) else null
            val count = item.amount().takeIf { it <= 0 && connection.countsNothing }
            if (note == null && count == null) return
            val noted = tag?.copy() ?: CompoundTag()
            if (note != null) noted.put(NOTE, note.copy())
            if (count != null) {
                noted.putInt(COUNT, count)
                item.setAmount(1)
            }
            item.setTag(noted)
        }

        /** The same item, back as the server has it. */
        fun restore(item: ViaItem?, user: UserConnection?) {
            val named: CompoundTag = item?.tag() ?: return
            if (!named.contains(NOTE) && !named.contains(COUNT)) return
            val tag = named.copy()
            val connection = user?.get(Connection::class.java)
            if (connection?.countsNothing == true) tag.getNumberTag(COUNT)?.let { item.setAmount(it.asInt()) }
            tag.remove(COUNT)
            val note = tag.getCompoundTag(NOTE)?.takeIf { it.getLong(CONNECTION) == connection?.id }
            tag.remove(NOTE)
            if (note != null) {
                note.getCompoundTag(FIELDS)?.let { restore(tag, it) }
                note.getCompoundTag(DAMAGE)?.let { if (it.getShort(BACK) == item.data()) item.setData(it.getShort(OWN)) }
            }
            item.setTag(tag.takeIf { !it.isEmpty || note?.getBoolean(EMPTY) == true })
        }
    }
}
