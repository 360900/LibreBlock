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

package org.libreblock.protocol.protocol.buffers.codec

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer

/** An item stack ("Slot"); null is an empty stack. Needs play buffers, for the session's registries. */
object SlotCodec : NetworkCodec<ItemStack?> {

    override fun read(buffer: InByteBuffer): ItemStack? {
        buffer as PlayInByteBuffer
        val count = buffer.readVarInt()
        if (count <= 0) return null
        val registries = buffer.session.registries
        val item = registries.item[buffer.readVarInt()]
        val added = buffer.readVarInt()
        val removed = buffer.readVarInt()
        val types = registries.dataComponentType
        val components = ItemComponents(
            LinkedHashMap<ResourceLocation, Any?>().apply { repeat(added) { val type = types[buffer.readVarInt()]; this[type] = ItemComponentCodecs[type].read(buffer) } },
            HashSet<ResourceLocation>().apply { repeat(removed) { this += types[buffer.readVarInt()] } },
        )
        return ItemStackUtil.of(item, count, buffer.session, components)
    }

    override fun write(buffer: OutByteBuffer, value: ItemStack?) {
        buffer as PlayOutByteBuffer
        if (value == null) return buffer.writeVarInt(0)
        val registries = buffer.session.registries
        buffer.writeVarInt(value.count)
        buffer.writeVarInt(registries.item.getId(value.item))
        val components = value.components
        buffer.writeVarInt(components.added.size)
        buffer.writeVarInt(components.removed.size)
        val types = registries.dataComponentType
        for ((type, data) in components.added) {
            buffer.writeVarInt(types.getId(type))
            val component = PlayOutByteBuffer(buffer.session).apply { ItemComponentCodecs[type].write(this, data) }.toArray()
            buffer.writeVarInt(component.size)
            buffer.writeBareByteArray(component)
        }
        for (type in components.removed) buffer.writeVarInt(types.getId(type))
    }
}
