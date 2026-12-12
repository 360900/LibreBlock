/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.world

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** `minecraft:set_time`: level world age and explicit clock values (world/time-weather-sync, rule 7). */
class TimeS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val age = buffer.readLong()
    val clocks: Map<ResourceLocation, Clock> = LinkedHashMap<ResourceLocation, Clock>().apply {
        val count = buffer.readVarInt()
        check(count >= 0) { "Negative clock count: $count" }
        for (i in 0 until count) {
            this[buffer.session.registries.worldClock[buffer.readVarInt()]] = Clock(buffer.readWideVarLong(), buffer.readFloat(), buffer.readFloat())
        }
    }

    override fun handle(session: PlaySession) {
        val world = session.world
        check(world.loaded) { "No level loaded" }
        session.clocks.advance(age)
        for ((key, clock) in clocks) session.clocks[key].set(clock.total, clock.partial, clock.rate)
        world.updateTime(age)
        session.telemetry.onTimeUpdate(age)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Time (age=$age, clocks=$clocks)" }
    }

    data class Clock(val total: Long, val partial: Float, val rate: Float)
}
