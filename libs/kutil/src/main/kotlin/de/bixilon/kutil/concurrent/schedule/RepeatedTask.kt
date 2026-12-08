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

import de.bixilon.kutil.concurrent.lock.locks.synced.SynchronizedLock
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.time.Interval
import de.bixilon.kutil.time.TimeUtil.now
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

data class RepeatedTask(
    val interval: Interval,
    val pool: ThreadPool = DefaultThreadPool,
    override val priority: Int = ThreadPool.Priorities.NORMAL,
    private val runnable: Runnable,
) : SchedulerTask {
    val lock = SynchronizedLock() // a different thread is releasing the lock
    val isExecuting get() = lock.isLocked
    override var next = now()
        private set
    var executions = 0
        private set

    private fun run() {
        assert(lock.isLocked)
        try {
            try {
                runnable.run()
                executions++
            } catch (exception: Throwable) {
                exception.printStackTrace()
            }
        } finally {
            lock.unlock()
        }
    }

    internal fun enqueue(time: ValueTimeMark) {
        assert(next <= time)
        if (!lock.lock(1.milliseconds)) {
            return
        }

        next = time + this.interval
        this.pool += ThreadPoolRunnable(this.priority, forcePool = true, this::run)
    }

    override fun reset() {
        next = now()
    }


    override fun toString() = "RepeatedTask(interval=$interval, priority=$priority, runnable=$runnable)"
}
