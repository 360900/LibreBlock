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
package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.chat.signature.Acknowledgement
import org.libreblock.data.chat.signature.ChatSignatureProperties
import org.libreblock.data.chat.signature.LastSeenMessageList
import org.libreblock.data.chat.signature.lastSeen.MessageSignatureData
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.item.items.legacy.ItemWithMeta
import org.libreblock.data.registries.registries.registry.MetaTypes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.time.Instant
import java.util.*

class PlayOutByteBuffer(val session: PlaySession) : OutByteBuffer() {
    val versionId = session.version.versionId


    override fun writeByteArray(data: ByteArray) {
        writeVarInt(data.size)
        super.writeBareByteArray(data)
    }

    fun writeBlockPosition(position: BlockPosition?) {
        if (position == null) {
            writeLong(0L) // 0,0,0
            return
        }
        writeLong((position.x.toLong() and 0x3FFFFFF shl 38) or ((position.z).toLong() and 0x3FFFFFF shl 12) or (position.y.toLong() and 0xFFF))
    }

    fun writeLegacyItemStack(stack: ItemStack?) {
        if (stack == null) {
            writeShort(-1)
            return
        }
        val item = stack.item
        val id = session.registries.item.getId(item)
        writeShort(id shr MetaTypes.ITEM.bits)
        writeByte(stack.count)
        writeShort(if (item is ItemWithMeta) item.getMeta(id, stack) else 0)
        writeNBT(stack.toNbt(session.version, session.registries))
    }

    fun writeItemStack(stack: ItemStack?) {
        val valid = stack != null
        writeBoolean(valid)
        if (!valid) return
        writeVarInt(session.registries.item.getId(stack.item))
        writeByte(stack.count)
        writeNBT(stack.toNbt(session.version, session.registries))
    }

    fun writeEntityId(entityId: Int) {
        writeVarInt(entityId)
    }

    fun writeNBT(nbt: Any?) {
        if (nbt is Map<*, *> && nbt.isEmpty()) return writeNBT(null)
        return writeNBT(nbt, false, false)
    }

    fun writePublicKey(key: PlayerPublicKey) {
        writeInstant(key.expiresAt)
        writeByteArray(key.publicKey.encoded)
        writeByteArray(key.signature)
    }

    fun writeSignatureData(signature: ByteArray) {
        check(signature.size == ChatSignatureProperties.SIGNATURE_SIZE) { "Signature size mismatch!" }
        writeBareByteArray(signature)
    }

    fun writeInstant(instant: Instant) {
        writeLong(instant.toEpochMilli())
    }

    fun writeLastSeenMessage(signatureData: MessageSignatureData) {
        writeUUID(signatureData.sender)
        writeByteArray(signatureData.signature)
    }

    fun writeLastSeenMessageList(list: LastSeenMessageList) {
        writeArray(list.entries) { writeLastSeenMessage(it) }
    }

    fun writeAcknowledgement(acknowledgement: Acknowledgement) {
        writeVarInt(acknowledgement.offset)
        writeBitSet(acknowledgement.acknowledged, 20)
    }

    fun writeBitSet(bitSet: BitSet, size: Int) {
        if (bitSet.length() > size) {
            throw IllegalArgumentException("Bit set is larger than size")
        }
        val array = bitSet.toByteArray()
        val bytes = -Math.floorDiv(-size, Byte.SIZE_BITS)
        for (index in 0 until bytes) {
            if (index >= array.size) {
                writeByte(0)
                continue
            }
            writeByte(array[index])
        }
    }
}
