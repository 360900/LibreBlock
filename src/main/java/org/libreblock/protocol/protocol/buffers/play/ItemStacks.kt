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

import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderSet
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

private object Removed

/**
 * The component patch: the two counts, then the added values and the removed ids.
 *
 * Reading builds an ordered map, added entries before removed entries; a repeated type keeps its first position and
 * its last value, and a removal beats an add. Added values equal to the item's defaults and removals of types the item
 * lacks are dropped when [defaults] is given.
 */
fun PlayInByteBuffer.readItemComponents(lengthPrefixed: Boolean = false, defaults: Map<ResourceLocation, Any?>? = null): ItemComponents {
    val types = session.registries.dataComponentType
    val addedCount = readVarInt()
    val removedCount = readVarInt()
    check(addedCount + removedCount >= 0) { "Negative patch size" }
    val entries = LinkedHashMap<ResourceLocation, Any?>()
    repeat(addedCount.coerceAtLeast(0)) {
        val type = types[readVarInt()]
        val value = if (lengthPrefixed) {
            val length = readVarInt()
            check(length >= 0) { "Negative component length" }
            ItemComponentCodecs[type].read(PlayInByteBuffer(readByteArray(length), session))
        } else {
            ItemComponentCodecs[type].read(this)
        }
        entries[type] = value
    }
    repeat(removedCount.coerceAtLeast(0)) {
        entries[types[readVarInt()]] = Removed
    }

    val added = LinkedHashMap<ResourceLocation, Any?>()
    val removed = LinkedHashSet<ResourceLocation>()
    for ((type, value) in entries) {
        if (value === Removed) {
            if (defaults == null || defaults.containsKey(type)) removed += type
        } else {
            if (defaults != null && defaults.containsKey(type) && ItemDefaults.equals(value, defaults[type])) continue
            added[type] = value
        }
    }
    return ItemComponents(added, removed)
}

/** A trade cost of `merchant_offers`: item id, count, then the exact components as a count of type and value pairs; null for an unknown item. */
fun PlayInByteBuffer.readTradeItem(): ItemStack? {
    val registries = session.registries
    val item = registries.item[readVarInt()]
    val count = readVarInt()
    val types = registries.dataComponentType
    val added = LinkedHashMap<ResourceLocation, Any?>()
    repeat(readVarInt()) {
        val type = types[readVarInt()]
        added[type] = ItemComponentCodecs[type].read(this)
    }
    return ItemStackUtil.of(item ?: return null, count, session, ItemComponents(added))
}

/** Writes a patch: both counts, every added entry in map order, then every removed entry in map order. */
fun PlayOutByteBuffer.writeItemComponents(components: ItemComponents, lengthPrefixed: Boolean = false) {
    val types = session.registries.dataComponentType
    writeVarInt(components.added.size)
    writeVarInt(components.removed.size)
    for ((type, data) in components.added) {
        writeVarInt(types.getId(type))
        if (lengthPrefixed) {
            val component = PlayOutByteBuffer(session).apply { ItemComponentCodecs[type].write(this, data) }.toArray()
            writeVarInt(component.size)
            writeBareByteArray(component)
        } else {
            ItemComponentCodecs[type].write(this, data)
        }
    }
    for (type in components.removed) writeVarInt(types.getId(type))
}

/** `ID Set` of items: a tag (wire 0) or direct item ids. Tags must be in the client's item tags. */
fun PlayInByteBuffer.readItemIdSet(allowEmpty: Boolean): Codecs.IdSet {
    val set = readHolderSet(session.registries.item, { session.tags.bound(MinecraftTagTypes.ITEM, it) }, { session.tags.tag(MinecraftTagTypes.ITEM, it) })
    val ids = set.ids
    if (ids != null && !allowEmpty) {
        check(ids.isNotEmpty()) { "Empty item id set" }
        check(ids.none { it == 0 }) { "Air in item id set" }
    }
    return set
}
