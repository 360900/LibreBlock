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

package org.libreblock.protocol.packets.s2c.configuration

import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.ItemNbt

class RegistriesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val registry = buffer.readResourceLocation()
    val entries = ArrayList<Pair<org.libreblock.data.registries.identified.ResourceLocation, Any?>>().apply {
        val count = buffer.readVarInt()
        require(count >= 0) { "Negative registry entry count: $count" }
        repeat(count) {
            val id = buffer.readResourceLocation()
            val data = if (buffer.readBoolean()) {
                buffer.readNbt(2097152, 512, accounted = true) ?: throw IllegalArgumentException("Registry entry ${id} has no NBT")
            } else {
                null
            }
            add(id to ItemNbt.normalize(data, dropNegativeZero = registry == DialogRegistry.REGISTRY))
        }
    }

    override fun handle(session: PlaySession) {
        session.configuration.addEntries(registry, (session.connection as? NetworkConnection)?.let { ViaTranslation.registryEntries(it.serverProtocol, registry, entries) } ?: entries)
        if (registry == DialogRegistry.REGISTRY) session.dialogs.entries = session.configuration.entries[registry]!!.toList()
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Registry data (registry=$registry, entries=${entries.size}, inline=${entries.count { it.second != null }})" }
    }
}
