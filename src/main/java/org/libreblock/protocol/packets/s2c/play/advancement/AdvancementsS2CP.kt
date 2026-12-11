/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play.advancement

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.bit.BitByte.isBit
import org.libreblock.advancements.Advancement
import org.libreblock.advancements.AdvancementDisplay
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.modding.event.events.AdvancementsUpdateEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readItemStackTemplate
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AdvancementsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val reset = buffer.readBoolean()
    val advancements: List<Pair<ResourceLocation, Advancement>> = buffer.readArray { buffer.readResourceLocation() to buffer.readAdvancement() }.toList()
    val remove: Set<ResourceLocation> = buffer.readSet { buffer.readResourceLocation() }
    val progress: Map<ResourceLocation, Map<String, Long?>> = buffer.readMap(
        key = { buffer.readResourceLocation() },
        value = { buffer.readMap(key = { buffer.readString() }, value = { buffer.readOptional { buffer.readLong() } }) },
    )
    val showAdvancements: Boolean = buffer.readBoolean()

    override fun handle(session: PlaySession) {
        if (reset) session.advancements.clear()
        for (id in remove) session.advancements.remove(id)
        for ((id, advancement) in advancements) session.advancements[id] = advancement
        if (!reset) {
            for ((id, criteria) in progress) {
                val advancement = session.advancements[id] ?: continue
                if (advancement.requirements.isNotEmpty() && advancement.requirements.all { group -> group.any { criteria[it] != null } }) {
                    session.telemetry.onAdvancementCompleted(id, advancement.sendsTelemetryEvent)
                }
            }
        }
        session.events.fire(AdvancementsUpdateEvent(session, reset, advancements.toMap(), remove, progress, showAdvancements))
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Advancements (reset=$reset, advancements=${advancements.size}, progress=${progress.size}, show=$showAdvancements)" }
        } else {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Advancements (reset=$reset, advancements=$advancements, progress=$progress)" }
        }
    }

    fun PlayInByteBuffer.readAdvancement(): Advancement {
        val parent = readOptional { readResourceLocation() }
        val display = readOptional { readDisplay() }
        val requirements = readArray { readArray { readString() }.toList() }.toList()
        val sendsTelemetry = readBoolean()
        val x = readFloat()
        val y = readFloat()

        return Advancement(
            parent = parent,
            display = display?.copy(position = Vec2f(x, y)),
            criteria = emptySet(),
            requirements = requirements,
            sendsTelemetryEvent = sendsTelemetry,
        )
    }

    fun PlayInByteBuffer.readDisplay(): AdvancementDisplay {
        val title = readNbtChatComponentWithoutQuota()
        val description = readNbtChatComponentWithoutQuota()
        val icon = readItemStackTemplate()
        val frame = AdvancementFrames.VALUES.getOrNull(readVarInt()) ?: AdvancementFrames.TASK
        val flags = readInt()
        val background = if (flags.isBit(0)) readResourceLocation() else null

        return AdvancementDisplay(
            title = title,
            description = description,
            icon = icon,
            frame = frame,
            background = background,
            position = Vec2f.EMPTY,
            toast = flags.isBit(1),
            hidden = flags.isBit(2),
        )
    }
}
