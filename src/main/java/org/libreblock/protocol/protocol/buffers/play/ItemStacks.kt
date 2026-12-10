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

package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.tags.MinecraftTagTypes

/** `Item stack template`: item registry id, count, component patch. Unlike `Slot`, it has no empty form and keeps its count. */
data class ItemStackTemplate(
    val item: Int,
    val count: Int,
    val components: ItemComponents,
)

fun PlayInByteBuffer.readItemStackTemplate(): ItemStackTemplate {
    val item = readVarInt()
    val count = readVarInt()
    check(count != 0) { "Item stack template with count 0" }
    check(item != 0) { "Item stack template with item air" }
    check(session.registries.item[item] != null) { "Unknown item $item" }
    return ItemStackTemplate(item, count, readItemComponents())
}

/** The component patch of a stack: the two counts, then the added component values and the removed component ids. */
fun PlayInByteBuffer.readItemComponents(): ItemComponents {
    val types = session.registries.dataComponentType
    val addedCount = readVarInt()
    val removedCount = readVarInt()
    val added = LinkedHashMap<ResourceLocation, Any?>()
    repeat(addedCount) {
        val type = types[readVarInt()]
        added[type] = ItemComponentCodecs[type].read(this)
    }
    val removed = HashSet<ResourceLocation>()
    repeat(removedCount) { removed += types[readVarInt()] }
    return ItemComponents(added, removed)
}

/** `ID Set` of items: a tag (wire 0) or direct item ids. Tags must be in the client's item tags. */
fun PlayInByteBuffer.readItemIdSet(allowEmpty: Boolean): Codecs.IdSet {
    val type = readVarInt()
    if (type == 0) {
        val tag = readResourceLocation()
        check(session.tags[MinecraftTagTypes.ITEM]?.get(tag) != null) { "Unknown item tag $tag" }
        return Codecs.IdSet(tag.toString(), null)
    }
    val count = type - 1
    check(count >= 0) { "Negative item id count: $count" }
    val ids = IntArray(count) { readVarInt() }
    if (!allowEmpty) {
        check(ids.isNotEmpty()) { "Empty item id set" }
        check(ids.none { it == 0 }) { "Air in item id set" }
    }
    return Codecs.IdSet(null, ids)
}
