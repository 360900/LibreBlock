/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering

import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.SimpleLatch
import java.util.concurrent.atomic.AtomicBoolean

/** Actions other threads hand to the render loop's [queue] and wait for; [stop] releases every waiting caller and refuses new actions. */
class RenderTasks(private val queue: Queue) {
    private val pending = HashSet<Task>()
    private var stopped = false

    val isStopped get() = synchronized(pending) { stopped }

    /** Runs [action] when the render loop works the queue and waits for it; `false` when the loop stopped before running it. Rethrows what [action] threw. */
    fun run(action: () -> Unit): Boolean {
        val task = Task(action)
        synchronized(pending) {
            if (stopped) return false
            pending += task
        }
        queue += task
        try {
            return task.await()
        } finally {
            synchronized(pending) { pending -= task }
        }
    }

    fun stop() {
        val tasks = synchronized(pending) {
            stopped = true
            pending.toList()
        }
        for (task in tasks) task.cancel()
    }

    private class Task(private val action: () -> Unit) : Runnable {
        private val claimed = AtomicBoolean(false)
        private val latch = SimpleLatch(1)
        private var ran = false
        private var error: Throwable? = null

        override fun run() {
            if (!claimed.compareAndSet(false, true)) return
            ran = true
            try {
                action()
            } catch (error: Throwable) {
                this.error = error
            } finally {
                latch.dec()
            }
        }

        fun cancel() {
            if (claimed.compareAndSet(false, true)) latch.dec()
        }

        fun await(): Boolean {
            latch.await()
            error?.let { throw it }
            return ran
        }
    }
}
