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
package org.libreblock.protocol.packets.s2c.play.sound

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.modding.event.events.PlaySoundEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions.V_16W02A
import org.libreblock.protocol.protocol.ProtocolVersions.V_17W15A
import org.libreblock.protocol.protocol.ProtocolVersions.V_17W18A
import org.libreblock.protocol.protocol.ProtocolVersions.V_22W14A
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.jetbrains.annotations.NotNull

class NamedSoundS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val soundEvent: ResourceLocation?
    val volume: Float
    val pitch: Float

    @NotNull
    var position: Vec3d? = null
        private set
    var category: SoundCategories? = null
        private set
    var seed: Long = 0L
        private set

    init {
        if (buffer.versionId in V_17W15A until V_17W18A) {
            this.category = SoundCategories[buffer.readVarInt()]
        }
        soundEvent = buffer.readResourceLocation()
        if (buffer.versionId in V_17W15A until V_17W18A) {
            buffer.readString() // parrot entity type
        }
        if (buffer.versionId < V_16W02A) {
            position = Vec3d(buffer.readInt() * 4, buffer.readInt() * 4, buffer.readInt() * 4)
        }
        if (buffer.versionId >= V_16W02A && (buffer.versionId !in V_17W15A until V_17W18A)) {
            this.category = SoundCategories[buffer.readVarInt()]
        }
        if (buffer.versionId >= V_16W02A) {
            position = Vec3d(buffer.readFixedPointNumberInt() * 4, buffer.readFixedPointNumberInt() * 4, buffer.readFixedPointNumberInt() * 4)
        }
        volume = buffer.readFloat()
        pitch = buffer.readSoundPitch()

        if (buffer.versionId >= V_22W14A) {
            seed = buffer.readLong()
        }
    }

    override fun handle(session: PlaySession) {
        soundEvent ?: return
        if (!session.profiles.audio.types.packet) {
            return
        }
        session.events.fire(PlaySoundEvent(session, this))
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) return
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Named sound event (sound=$soundEvent, volume=$volume, pitch=$pitch, position=$position, category=$category)" }
    }
}
