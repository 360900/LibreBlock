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

package org.libreblock.commands.parser.minecraft.time

import org.libreblock.data.world.time.WorldTime
import org.libreblock.protocol.network.session.play.tick.TickUtil
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import kotlin.math.roundToInt
import kotlin.time.Duration

enum class TimeUnit(val convert: (Float) -> Duration) {
    TICKS({ it.roundToInt().ticks.duration }),
    SECONDS({ (it * TickUtil.TICKS_PER_SECOND).roundToInt().ticks.duration }),
    DAYS({ (it * WorldTime.TICKS_PER_DAY).roundToInt().ticks.duration }),
    ;

    companion object {
        val UNITS = listOf("t", "s", "d")

        fun fromUnit(char: Int?): TimeUnit {
            return when (char) {
                null, 't'.code -> TICKS
                's'.code -> SECONDS
                'd'.code -> DAYS
                else -> throw IllegalArgumentException("Invalid unit: ${char.toChar()}")
            }
        }
    }
}
