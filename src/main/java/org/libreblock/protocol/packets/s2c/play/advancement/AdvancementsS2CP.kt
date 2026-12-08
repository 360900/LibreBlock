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

package org.libreblock.protocol.packets.s2c.play.advancement

import de.bixilon.kutil.bit.BitByte.isBit
import org.libreblock.advancements.Advancement
import org.libreblock.advancements.AdvancementDisplay
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.advancements.AdvancementProgress
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions.V_23W18A
import org.libreblock.protocol.protocol.ProtocolVersions.V_23W35A
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AdvancementsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val reset = buffer.readBoolean()
    val advancements: Map<ResourceLocation, Advancement>
    val remove: Set<ResourceLocation>
    val progress: Map<ResourceLocation, Set<AdvancementProgress>>

    init {
        this.advancements = buffer.readMap(key = { buffer.readResourceLocation() }, value = { buffer.readAdvancement() })
        this.remove = buffer.readSet { buffer.readResourceLocation() }

        this.progress = buffer.readMap(key = { buffer.readResourceLocation() }, value = { buffer.readSet { buffer.readProgress() } })
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Advancements (reset=$reset, advancements=${advancements.size}, progress=${progress.size})" }
        } else {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Advancements (reset=$reset, advancements=$advancements, progress=$progress)" }
        }
    }

    fun PlayInByteBuffer.readProgress(): AdvancementProgress {
        val criterion = readString()
        val archiveTime = readOptional { readLong() }

        return AdvancementProgress(
            criterion = criterion,
            archiveTime = archiveTime,
        )
    }

    fun PlayInByteBuffer.readAdvancement(): Advancement {
        val parent = readOptional { readResourceLocation() }
        val display = readOptional { readDisplay() }
        var criteria = emptySet<String>()
        if (versionId < V_23W35A) {
            criteria = readSet { readString() }
        }
        val requirements = readSet { readSet { readString() } }
        if (versionId >= V_23W18A) { // TODO: not 100% sure
            val sendTelemetry = readBoolean()
        }

        return Advancement(
            parent = parent,
            display = display,
            criteria = criteria,
            requirements = requirements,
        )
    }

    fun PlayInByteBuffer.readDisplay(): AdvancementDisplay {
        val title = readNbtChatComponent()
        val description = readNbtChatComponent()
        val icon = readItemStack()
        val frame = AdvancementFrames[readVarInt()]
        val flags = readInt()
        val background = if (flags.isBit(0)) readResourceLocation() else null
        val position = readVec2f()

        return AdvancementDisplay(
            title = title,
            description = description,
            icon = icon,
            frame = frame,
            background = background,
            position = position,
        )
    }
}
