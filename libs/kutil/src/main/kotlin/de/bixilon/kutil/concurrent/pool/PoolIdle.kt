/*
 * KUtil
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.concurrent.pool

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration

/** Counts the tasks of a pool that are queued or running, and lets threads wait until there are none. */
class PoolIdle {
    private val lock = ReentrantLock()
    private val none = lock.newCondition()
    private var pending = 0

    fun begin() = lock.withLock { pending++ }

    fun end() = lock.withLock {
        if (--pending == 0) none.signalAll()
    }

    /** Waits until no task is queued or running, at most [timeout]; false when one still is. */
    fun await(timeout: Duration): Boolean = lock.withLock {
        var nanos = timeout.inWholeNanoseconds
        while (pending > 0) {
            if (nanos <= 0L) return false
            nanos = none.awaitNanos(nanos)
        }
        return true
    }
}
