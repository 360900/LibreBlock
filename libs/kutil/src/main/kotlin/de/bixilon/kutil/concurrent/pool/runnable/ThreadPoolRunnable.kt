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

package de.bixilon.kutil.concurrent.pool.runnable

import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.time.TimeUtil.now

class ThreadPoolRunnable(
    val priority: Int = ThreadPool.Priorities.NORMAL,
    val forcePool: Boolean = false,
    val runnable: Runnable,
) : Comparable<ThreadPoolRunnable> {
    private val creation = now()


    override fun compareTo(other: ThreadPoolRunnable): Int {
        var difference = other.priority - priority
        if (difference != 0) return difference

        difference = creation.compareTo(other.creation)
        if (difference != 0) return difference

        return 0
    }

    override fun toString() = "ThreadPoolRunnable(priority=$priority, forcePool=$forcePool, runnable=$runnable)"
}
