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
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AdvancementsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val reset = buffer.readBoolean()
    val advancements: Map<ResourceLocation, Advancement>
    val remove: Set<ResourceLocation>
    val progress: Map<ResourceLocation, Set<AdvancementProgress>>
    val showAdvancements: Boolean

    init {
        var advancements: Map<ResourceLocation, Advancement> = emptyMap()
        var remove: Set<ResourceLocation> = emptySet()
        var progress: Map<ResourceLocation, Set<AdvancementProgress>> = emptyMap()
        var showAdvancements = false
        try {
            advancements = buffer.readMap(key = { buffer.readResourceLocation() }, value = { buffer.readAdvancement() })
            remove = buffer.readSet { buffer.readResourceLocation() }
            progress = buffer.readMap(key = { buffer.readResourceLocation() }, value = { buffer.readSet { buffer.readProgress() } })
            showAdvancements = buffer.readBoolean()
        } catch (error: Exception) {
            if (warned.compareAndSet(false, true)) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Unsupported advancement data, skipping: $error" }
            }
            buffer.offset = buffer.data.offset + buffer.size
        }
        this.advancements = advancements
        this.remove = remove
        this.progress = progress
        this.showAdvancements = showAdvancements

        if (buffer.remaining > 0) {
            if (warned.compareAndSet(false, true)) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Unsupported advancement data, skipping" }
            }
            buffer.offset = buffer.data.offset + buffer.size
        }
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Advancements (reset=$reset, advancements=${advancements.size}, progress=${progress.size}, show=$showAdvancements)" }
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
        val criteria = emptySet<String>()
        val requirements = readSet { readSet { readString() } }
        readBoolean() // send telemetry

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

    companion object {
        private val warned = java.util.concurrent.atomic.AtomicBoolean()
    }
}
