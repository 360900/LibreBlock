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

package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.chat.signature.Acknowledgement
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentHash

/** `Hashed Slot`: each added component's data form hashed with CRC32C. */
fun PlayOutByteBuffer.writeHashedSlot(stack: ItemStack?) {
    if (stack == null) {
        writeBoolean(false)
        return
    }
    val types = session.registries.dataComponentType
    val added = stack.components.added.map { (type, value) ->
        val form = ComponentDataForm.of(type, value, session.registries) ?: throw IllegalArgumentException("Component $type has no data form")
        types.getId(type) to ItemComponentHash.hashNode(form)
    }
    writeBoolean(true)
    writeVarInt(session.registries.item.getId(stack.item))
    writeVarInt(stack.count)
    writeVarInt(added.size)
    for ((type, hash) in added) {
        writeVarInt(type)
        writeInt(hash)
    }
    writeVarInt(stack.components.removed.size)
    for (type in stack.components.removed) writeVarInt(types.getId(type))
}

/** Packet checksum of the last seen signatures, `Arrays.hashCode` as documented. */
fun Acknowledgement.packetChecksum(): Byte {
    if (lastSeen.entries.isEmpty()) return 0
    val checksums = ByteArray(lastSeen.entries.size) { lastSeen.entries[it].signature.contentHashCode().toByte() }
    val checksum = checksums.contentHashCode().toByte()
    return if (checksum.toInt() == 0) 1 else checksum
}
