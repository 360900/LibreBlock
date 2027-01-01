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

import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readItemComponents
import org.libreblock.protocol.protocol.buffers.play.writeItemComponents
import org.libreblock.protocol.via.ItemTranslation
import org.libreblock.protocol.via.ViaTranslation

/** An item stack ("Slot"); null is an empty stack. Needs play buffers, for the session's registries. */
object SlotCodec : NetworkCodec<ItemStack?> {

    override fun read(buffer: InByteBuffer): ItemStack? {
        buffer as PlayInByteBuffer
        return readSlot(buffer, false)
    }

    override fun write(buffer: OutByteBuffer, value: ItemStack?) {
        buffer as PlayOutByteBuffer
        writeSlot(buffer, value, false)
    }

    fun readSlot(buffer: PlayInByteBuffer, lengthPrefixed: Boolean): ItemStack? {
        val stack = readPacked(buffer, lengthPrefixed) ?: return null
        return if (ViaTranslation.countsNothing(buffer.session.connection)) ItemTranslation.unpack(stack, buffer.session) else stack
    }

    internal fun readPacked(buffer: PlayInByteBuffer, lengthPrefixed: Boolean): ItemStack? {
        val count = buffer.readVarInt()
        if (count <= 0) return null
        val registries = buffer.session.registries
        val id = buffer.readVarInt()
        require(registries.item.contains(id)) { "Unknown item id $id" }
        val item = registries.item.getOrNull(id)
        val defaults = item?.let { ItemDefaults.of(it, registries) }
        val components = buffer.readItemComponents(lengthPrefixed, defaults)
        if (item == null) return null
        val stack = ItemStackUtil.of(item, count, buffer.session, components) ?: return null
        if (lengthPrefixed) {
            require(stack.count in 1..99) { "Creative slot count ${stack.count}" }
            for ((type, value) in components.added) ComponentDataForm.of(type, value, registries)
        }
        return stack
    }

    fun writeSlot(buffer: PlayOutByteBuffer, value: ItemStack?, lengthPrefixed: Boolean) {
        val value = value?.let { ItemTranslation.pack(it, buffer.session) } ?: return buffer.writeVarInt(0)
        val registries = buffer.session.registries
        buffer.writeVarInt(value.count)
        buffer.writeVarInt(registries.item.getId(value.item))
        buffer.writeItemComponents(ViaTranslation.componentsToServer(buffer.session.connection, value.components, value.item, registries), lengthPrefixed)
    }
}

/** The length-prefixed slot of `set creative mode slot`: every added value carries its own byte length. */
object CreativeSlotCodec : NetworkCodec<ItemStack?> {
    override fun read(buffer: InByteBuffer): ItemStack? = SlotCodec.readSlot(buffer as PlayInByteBuffer, true)

    override fun write(buffer: OutByteBuffer, value: ItemStack?) = SlotCodec.writeSlot(buffer as PlayOutByteBuffer, value, true)
}
