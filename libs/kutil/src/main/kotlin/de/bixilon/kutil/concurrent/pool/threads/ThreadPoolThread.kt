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

package de.bixilon.kutil.concurrent.pool.threads

import de.bixilon.kutil.concurrent.pool.ThreadPoolStates

class ThreadPoolThread(
    val manager: ThreadManager,
    name: String,
    priority: Int,
) : Thread() {

    init {
        this.name = name
        this.priority = priority
    }

    override fun run() {
        try {
            manager.threads.incrementAndGet()
            loop()
        } finally {
            manager.threads.decrementAndGet()
        }
    }


    private fun shouldStop() = manager.pool.state == ThreadPoolStates.STOPPING || manager.pool.state == ThreadPoolStates.STOPPED

    // own frame, so the finished runnable is not kept alive while waiting for the next one
    private fun runNext() {
        val runnable = try {
            manager.queue.take()
        } catch (exception: InterruptedException) {
            return
        }
        try {
            manager.pool.executor.execute(runnable)
        } finally {
            manager.pool.idle.end()
        }
    }

    private fun loop() {
        while (!shouldStop()) {
            runNext()
        }
    }
}
