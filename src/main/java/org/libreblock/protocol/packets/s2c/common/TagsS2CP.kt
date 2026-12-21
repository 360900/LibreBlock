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

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.TagManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class TagsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    private val registries = buffer.session.registries
    val raw = linkedMapOf<ResourceLocation, Map<ResourceLocation, IntArray>>()

    /** These tags bound to the registries the packet was read with. */
    val tags by lazy { TagManager().with(SyncedRegistryCollector.bind(registries, raw, emptySet(), false), SyncedRegistryCollector.ids(registries, raw)) }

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

    override fun handle(session: PlaySession) {
        if ((session.connection as? NetworkConnection)?.state == ProtocolStates.CONFIGURATION) {
            session.configuration.addTags(raw)
            return
        }
        session.tags = session.tags.with(SyncedRegistryCollector.bind(session.registries, raw, BuiltinRegistries.identifiers, session.version >= ProtocolVersions.V_26_4), SyncedRegistryCollector.ids(session.registries, raw))
        SyncedRegistryCollector.bindTimelineTags(session.registries, raw)
        ItemDefaults.bind(session.registries, session.tags)
        session.player.items.creative.onTags()
        raw[DialogRegistry.REGISTRY]?.let { session.dialogs.tags = it }
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Tags (registries=${raw.keys})" }
    }
}
