/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.network.network.client.netty.packet.receiver

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Applies world packets, and in play the other ordered packets, in packet order off the receiving thread. */
class WorldPacketQueue {
    private val tasks = ArrayDeque<() -> Unit>()
    private val lock = ReentrantLock()
    private var scheduled = false

    operator fun plusAssign(task: () -> Unit) {
        synchronized(tasks) {
            tasks += task
            if (scheduled) return
            scheduled = true
        }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.HIGH) { work() }
    }

    private fun work() {
        while (true) lock.withLock {
            val task = synchronized(tasks) { tasks.removeFirstOrNull().also { if (it == null) scheduled = false } } ?: return
            task()
        }
    }

    /** Runs every queued packet on the calling thread, waiting for the one in progress. */
    fun drain() {
        while (true) lock.withLock {
            val task = synchronized(tasks) { tasks.removeFirstOrNull() } ?: return
            task()
        }
    }
}
