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
package org.libreblock.protocol.packets.s2c.common

import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.via.OlderContent
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class FeaturesS2CP(val features: Set<ResourceLocation>) : PlayS2CPacket {

    constructor(buffer: PlayInByteBuffer) : this(LinkedHashSet<ResourceLocation>().apply {
        val count = buffer.readVarInt()
        require(count >= 0) { "Negative feature count: $count" }
        repeat(count) { add(buffer.readResourceLocation()) }
    })

    fun write(buffer: PlayOutByteBuffer) {
        buffer.writeVarInt(features.size)
        for (feature in features) buffer.writeResourceLocation(feature)
    }

    override fun handle(session: PlaySession) {
        session.features = FeatureFlags.enabled(features, OlderContent.features(session.connection.serverProtocol))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Features (features=$features)" }
    }
}
