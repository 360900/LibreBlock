/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.versions

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.vanilla.VanillaRelease
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.registry.PacketMapping
import org.libreblock.protocol.protocol.PacketDirections
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object VersionLoader {
    private val INDEX = libreblock("mapping/versions.json")
    const val VANILLA = "26.4"
    const val PROTOCOL = 778

    private fun loadMapping(state: ProtocolStates, direction: PacketDirections, mapping: PacketMapping, names: List<String>) {
        for ((id, name) in names.withIndex()) {
            val type = DefaultPackets[direction][state]?.get(name)
            if (type == null) {
                Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Can not find packet $name in $state $direction!" }
                continue
            }
            mapping.register(state, type, id)
        }
    }

    private fun loadMapping(data: Any, direction: PacketDirections): PacketMapping {
        val mapping = PacketMapping(direction)
        when (data) {
            is List<*> -> loadMapping(ProtocolStates.PLAY, direction, mapping, data.unsafeCast())
            is Map<*, *> -> {
                for ((state, names) in data) {
                    loadMapping(ProtocolStates[state!!]!!, direction, mapping, names.unsafeCast())
                }
            }

            else -> throw IllegalArgumentException("Can not load packet mapping $data")
        }
        return mapping
    }


    private fun load(id: Int, index: VersionIndex, data: JsonObject = index[id]!!): Version {
        Versions.getById(id)?.let { return it }

        val name = data["name"]!!.toString()
        val protocolId = data["protocol_id"]?.toInt() ?: id
        val type = data["type"]?.toString()?.let { VersionTypes[it] } ?: VersionTypes.SNAPSHOT

        val s2c: PacketMapping
        val c2s: PacketMapping

        val packets = data["packets"]
        if (packets is Int) {
            val version = load(packets, index)
            s2c = version.s2c
            c2s = version.c2s
        } else {
            if (packets !is Map<*, *>) throw IllegalArgumentException()
            s2c = loadMapping(packets["s2c"]!!, PacketDirections.SERVER_TO_CLIENT)
            c2s = loadMapping(packets["c2s"]!!, PacketDirections.CLIENT_TO_SERVER)
        }

        val version = Version(name, id, protocolId, type, s2c, c2s)
        Versions.register(version)
        return version
    }

    /** Packet ids from the release's own data generator, matched to our packets by vanilla packet id. */
    private fun mapping(packets: Map<String, Map<String, Map<String, Int>>>): Pair<PacketMapping, PacketMapping> {
        val s2c = PacketMapping(PacketDirections.SERVER_TO_CLIENT)
        val c2s = PacketMapping(PacketDirections.CLIENT_TO_SERVER)
        for ((name, directions) in packets) {
            val state = ProtocolStates[name] ?: continue
            for ((mapping, bound) in arrayOf(s2c to "clientbound", c2s to "serverbound")) {
                for ((packet, id) in directions[bound] ?: continue) {
                    val type = DefaultPackets[mapping.direction][state]?.get(packet.removePrefix("minecraft:"))
                    if (type == null) {
                        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Can not find packet $packet in $state ${mapping.direction}!" }
                        continue
                    }
                    mapping.register(state, type, id)
                }
            }
        }
        return s2c to c2s
    }

    fun load(latch: AbstractLatch?) {
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loading versions..." }
        val index: VersionIndex = IntegratedAssets.DEFAULT[INDEX].readJson()

        for ((versionId, data) in index) {
            load(versionId, index, data)
        }
        Versions.register(VanillaRelease(VANILLA).let { Version(it.name, ProtocolVersions.V_26_4, PROTOCOL, VersionTypes.RELEASE, lazy { mapping(it.data.packets) }) })

        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Versions loaded!" }
    }
}

