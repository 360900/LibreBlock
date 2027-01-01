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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentHash
import org.libreblock.protocol.via.ItemTranslation
import org.libreblock.protocol.via.ViaTranslation

/** `Hashed Slot`: each added component's data form hashed with CRC32C. */
fun PlayOutByteBuffer.writeHashedSlot(stack: ItemStack?) {
    val stack = stack?.let { ItemTranslation.pack(it, session) } ?: return writeBoolean(false)
    val types = session.registries.dataComponentType
    val components = ViaTranslation.componentsToServer(session.connection, stack.components, stack.item, session.registries)
    require(components.added.size <= 256) { "Too many added components in hashed slot" }
    require(components.removed.size <= 256) { "Too many removed components in hashed slot" }
    val added = components.added.map { (type, value) ->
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
    writeVarInt(components.removed.size)
    for (type in components.removed) writeVarInt(types.getId(type))
}
