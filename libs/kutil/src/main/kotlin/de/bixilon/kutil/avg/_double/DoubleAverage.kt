/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.avg._double

import de.bixilon.kutil.avg.Average
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.time.Interval
import de.bixilon.kutil.time.TimeUtil.now
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class DoubleAverage(
    override val interval: Interval,
    val default: Double = 0.0,
) : Average {
    private val lock = Lock.lock()
    private val data: MutableList<DoubleAvgEntry> = ArrayList()
    private var dirty = false
    private var lastAVG = default

    val avg: Double
        get() = lock.locked {
            cleanup()
            if (!dirty) {
                return lastAVG
            }
            if (data.size == 0) {
                return this.default
            }

            var total = 0.0
            for (entry in data) {
                total += entry.value
            }

            lastAVG = total / data.size
            dirty = false
            return lastAVG
        }

    private fun cleanup(time: ValueTimeMark = now()) {
        this.dirty = this.cleanup(time, this.data.unsafeCast()) || this.dirty
    }

    fun add(value: Double) {
        val now = now()
        lock.lock()
        cleanup(now)
        data += DoubleAvgEntry(now, value)
        dirty = true
        lock.unlock()
    }

    operator fun plusAssign(value: Double) = add(value)
}
