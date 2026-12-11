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
package org.libreblock.protocol.packets.s2c.common

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.RegistryLookups.tagIds
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.MinecraftTagTypes.BLOCK
import org.libreblock.tags.MinecraftTagTypes.ENTITY_TYPE
import org.libreblock.tags.MinecraftTagTypes.FLUID
import org.libreblock.tags.MinecraftTagTypes.GAME_EVENT
import org.libreblock.tags.MinecraftTagTypes.ITEM
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet

class TagsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val raw = linkedMapOf<ResourceLocation, Map<ResourceLocation, IntArray>>()
    val tags: TagManager

    init {
        val registries = buffer.readVarInt()
        require(registries >= 0) { "Negative registry count: $registries" }
        for (i in 0 until registries) {
            val identifier = buffer.readResourceLocation()
            val count = buffer.readVarInt()
            require(count >= 0) { "Negative tag count: $count" }
            val entries = linkedMapOf<ResourceLocation, IntArray>()
            for (index in 0 until count) {
                val key = buffer.readResourceLocation()
                val size = buffer.readVarInt()
                require(size >= 0) { "Negative tag entry count: $size" }
                entries[key] = IntArray(size) { buffer.readVarInt() }
            }
            raw[identifier] = entries
        }
        val tags: MutableMap<ResourceLocation, TagList<*>> = linkedMapOf()
        for ((identifier, entries) in raw) {
            tags[identifier] = when (identifier) {
                BLOCK -> build(entries, buffer.session.registries.block)
                ITEM -> build(entries, buffer.session.registries.item)
                FLUID -> build(entries, buffer.session.registries.fluid)
                ENTITY_TYPE -> build(entries, buffer.session.registries.entityType)
                GAME_EVENT -> build(entries, Registry())
                else -> build(entries, Registry())
            }
        }
        val ids = raw.mapValues { (identifier, entries) ->
            val registry = if (identifier.namespace == Namespaces.MINECRAFT && identifier.path in BuiltinRegistries.names) buffer.session.registries[identifier] else null
            if (registry == null) entries else entries.mapValues { registry.tagIds(it.value) }
        }
        this.tags = TagManager(tags.unsafeCast(), ids)
    }

    fun write(buffer: PlayOutByteBuffer) {
        buffer.writeVarInt(raw.size)
        for ((registry, tags) in raw) {
            buffer.writeResourceLocation(registry)
            buffer.writeVarInt(tags.size)
            for ((name, entries) in tags) {
                buffer.writeResourceLocation(name)
                buffer.writeVarInt(entries.size)
                for (entry in entries) buffer.writeVarInt(entry)
            }
        }
    }

    private fun <T : RegistryItem> build(entries: Map<ResourceLocation, IntArray>, registry: Registry<T>): TagList<T> {
        return TagList(entries.mapValues { (_, ids) ->
            val items: MutableSet<T> = ObjectOpenHashSet()
            for (id in ids) items += registry.getOrNull(id) ?: continue
            Tag(items)
        })
    }

    override fun handle(session: PlaySession) {
        session.tags = tags
        session.player.items.creative.onTags()
        raw[DialogRegistry.REGISTRY]?.let { session.dialogs.tags = it }
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Tags (tags=$tags)" }
    }
}
