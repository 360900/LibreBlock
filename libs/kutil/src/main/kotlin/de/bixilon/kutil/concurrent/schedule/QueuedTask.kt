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

package de.bixilon.kutil.concurrent.schedule

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.time.Delay
import de.bixilon.kutil.time.TimeUtil.now
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

data class QueuedTask(
    val delay: Delay,
    val pool: ThreadPool = DefaultThreadPool,
    override val priority: Int = ThreadPool.Priorities.NORMAL,
    private val runnable: Runnable,
) : SchedulerTask {
    override var next: ValueTimeMark = now() + delay
        private set

    internal fun enqueue(time: ValueTimeMark) {
        assert(next <= time)
        this.next = time + Duration.INFINITE
        this.pool += ThreadPoolRunnable(this.priority, forcePool = true, runnable)
    }

    override fun reset() {
        next = now() + delay
    }

    override fun toString() = "QueuedTask(delay=$delay, priority=$priority, runnable=$runnable)"
}
