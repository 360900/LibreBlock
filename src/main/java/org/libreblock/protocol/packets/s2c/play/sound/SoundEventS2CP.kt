/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
import org.libreblock.modding.event.events.PlaySoundEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class SoundEventS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val soundEvent = buffer.readSound()
    val category = SoundCategories[buffer.readVarInt()]
    val position = Vec3d(buffer.readFixedPointNumberInt() * 4, buffer.readFixedPointNumberInt() * 4, buffer.readFixedPointNumberInt() * 4)
    val volume = buffer.readFloat()
    val pitch = buffer.readSoundPitch()
    val seed = buffer.readLong()

    override fun handle(session: PlaySession) {
        if (!session.profiles.audio.types.packet) {
            return
        }
        session.events.fire(PlaySoundEvent(session, this))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Sound event (category=$category, position=$position, sound=$soundEvent, volume=$volume, pitch=$pitch, seed=$seed)" }
    }
}
