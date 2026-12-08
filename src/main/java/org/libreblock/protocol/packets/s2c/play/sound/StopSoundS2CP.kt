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

import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class StopSoundS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val category: SoundCategories?
    val sound: ResourceLocation?

    init {
        var category: SoundCategories? = null
        var sound: ResourceLocation? = null
        if (buffer.versionId < ProtocolVersions.V_17W45A) { // ToDo: these 2 values need to be switched in before 1.12.2
            category = SoundCategories.valueOf(buffer.readString().uppercase())
            sound = buffer.readResourceLocation()
        } else {
            val flags = buffer.readByte()
            if (isBitMask(flags.toInt(), 0x01)) {
                category = SoundCategories[buffer.readVarInt()]
            }
            if (isBitMask(flags.toInt(), 0x02)) {
                sound = buffer.readResourceLocation()
            }
        }
        this.category = category
        this.sound = sound
    }

    override fun handle(session: PlaySession) {
        sound?.let { session.world.audio?.stop(it) }
        // ToDo: Category
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Stop sound (category=$category, sound=$sound)" }
    }
}
