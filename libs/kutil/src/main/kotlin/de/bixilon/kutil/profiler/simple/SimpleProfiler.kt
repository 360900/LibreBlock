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

package de.bixilon.kutil.profiler.simple

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.time.TimeUtil
import kotlin.time.TimeSource

class SimpleProfiler {
    private val lock = Lock.lock()
    val results: MutableList<ProfilerSegment> = ArrayList()

    fun add(name: String, start: TimeSource.Monotonic.ValueTimeMark, end: TimeSource.Monotonic.ValueTimeMark) {
        val segment = ProfilerSegment(name, start, end, Thread.currentThread())

        lock.locked { results += segment }
    }

    inline operator fun <T> invoke(name: String, runnable: () -> T): T {
        val start = TimeUtil.now()
        val result = runnable.invoke()
        val end = TimeUtil.now()

        add(name, start, end)

        return result
    }

    companion object {

        inline operator fun <T> SimpleProfiler?.invoke(name: String, runnable: () -> T): T {
            if (this == null) return runnable.invoke()
            return invoke(name, runnable)
        }
    }
}
