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

package org.libreblock.protocol.network.session.play.tick

import de.bixilon.kutil.time.TimeUtil.now
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Counts the GUI ticks a frame runs: one per elapsed target interval, at most 10, without losing the remainder (world/time-weather-sync, rules 19, 20 and 23). */
class FrameTicks {
    private var last: ValueTimeMark? = null

    fun due(time: ValueTimeMark = now(), target: Float = TickTimer.GAME.target): Int {
        val last = this.last ?: run { this.last = time; return 1 }
        val interval = target.toDouble().milliseconds
        val ticks = ((time - last) / interval).toInt()
        if (ticks <= 0) return 0
        this.last = if (ticks > TickTimer.MAX_TICKS) time else last + interval * ticks
        return minOf(ticks, TickTimer.MAX_TICKS)
    }
}
