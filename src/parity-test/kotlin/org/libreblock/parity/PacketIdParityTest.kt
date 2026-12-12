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

package org.libreblock.parity

import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.registry.PacketMapping
import org.libreblock.protocol.protocol.DefaultPacketMapping
import org.libreblock.protocol.protocol.PacketDirections
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test
import java.nio.file.Files

/** Every packet we implement gets the id vanilla's `reports/packets.json` gives it. */
class PacketIdParityTest {

    @BeforeClass
    fun setup() = ParityClient.boot()

    /** Protocol state -> direction (`clientbound`, `serverbound`) -> packet id -> numeric id. */
    private fun vanilla(): Map<String, Map<String, Map<String, Int>>> = Files.newInputStream(ParityUtil.release(VersionLoader.VANILLA).data.dir / "reports" / "packets.json").use { Jackson.MAPPER.readTree(it) }
        .properties().associate { (state, json) -> state to json.properties().associate { (direction, packets) -> direction to packets.properties().associate { (id, packet) -> id to packet["protocol_id"].asInt() } } }

    @Test
    fun `packet ids match vanilla`() {
        val version = Versions[VersionLoader.VANILLA]!!
        val errors = mutableListOf<String>()
        for ((name, directions) in vanilla()) {
            val state = ProtocolStates[name]!!
            for ((direction, bound) in arrayOf(PacketDirections.SERVER_TO_CLIENT to "clientbound", PacketDirections.CLIENT_TO_SERVER to "serverbound")) {
                val fixed = if (direction == PacketDirections.SERVER_TO_CLIENT) DefaultPacketMapping.S2C_PACKET_MAPPING else DefaultPacketMapping.C2S_PACKET_MAPPING
                for ((packet, id) in directions[bound] ?: continue) {
                    val type = DefaultPackets[direction][state]?.get(packet.removePrefix("minecraft:")) ?: continue
                    val ours = version[direction][state, type].takeIf { it != PacketMapping.INVALID_ID } ?: fixed[state, type]
                    if (ours != id) errors += "$name $bound $packet: ours=$ours vanilla=$id"
                }
            }
        }
        assertEquals(errors, emptyList<String>())
    }
}
