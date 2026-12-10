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

/** `Hashed Slot`: component data is replaced by CRC32C hashes, which the documentation leaves undefined. */
fun PlayOutByteBuffer.writeHashedSlot(stack: ItemStack?) {
    writeBoolean(stack != null)
    if (stack == null) return
    writeVarInt(session.registries.item.getId(stack.item))
    writeVarInt(stack.count)
    writeVarInt(0) // components to add: hashes are undocumented
    writeVarInt(0) // components to remove
}

/** Packet checksum of the last seen signatures, `Arrays.hashCode` as documented. */
fun Acknowledgement.packetChecksum(): Byte {
    if (lastSeen.entries.isEmpty()) return 0
    val checksums = ByteArray(lastSeen.entries.size) { lastSeen.entries[it].signature.contentHashCode().toByte() }
    val checksum = checksums.contentHashCode().toByte()
    return if (checksum.toInt() == 0) 1 else checksum
}
