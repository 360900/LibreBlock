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

package de.bixilon.kutil.concurrent.lock.locks.synced

import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.time.TimeUtil.now
import kotlin.time.Duration

@Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
class SynchronizedRWLock(
    private val lock: Object = Object(),
) : RWLock {
    @Volatile
    private var readers = 0

    @Volatile
    override var isLocked = false
        private set

    override val isAcquired get() = readers > 0

    override fun acquire(timeout: Duration): Boolean = synchronized(lock) {
        if (timeout.isNegative()) throw IllegalArgumentException("timeout <= 0")
        val start = now()
        var time = start
        while (isLocked) {
            val waited = time - start
            if (waited >= timeout) return false
            ignoreAll { lock.wait((timeout - waited).inWholeMilliseconds) }
            time = now()
        }
        readers++
        lock.notifyAll()
        return true
    }

    override fun acquire() = synchronized(lock) {
        while (isLocked) {
            ignoreAll { lock.wait() }
        }
        readers++
        lock.notifyAll()
    }

    override fun release() = synchronized(lock) {
        if (readers <= 0) throw IllegalMonitorStateException()
        readers--
        lock.notifyAll()
    }

    override fun lock(timeout: Duration): Boolean = synchronized(lock) {
        if (timeout.isNegative()) throw IllegalArgumentException("timeout <= 0")
        val start = now()
        var time = start
        while (isLocked || readers > 0) {
            val waited = time - start
            if (waited >= timeout) return false
            ignoreAll { lock.wait((timeout - waited).inWholeMilliseconds) }
            time = now()
        }
        isLocked = true
        lock.notifyAll()
        return true
    }

    override fun lock() = synchronized(lock) {
        while (isLocked || readers > 0) {
            ignoreAll { lock.wait() }
        }
        isLocked = true
        lock.notifyAll()
    }

    override fun unlock() = synchronized(lock) {
        if (!isLocked) throw IllegalMonitorStateException()
        isLocked = false
        lock.notifyAll()
    }

    override fun toString() = "SynchronizedRWLock(locked=$isLocked, readers=$readers)"
}
