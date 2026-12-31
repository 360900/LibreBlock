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

package org.libreblock.main

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import java.util.concurrent.CountDownLatch

/** Work of the start on the pool. A failure goes to whoever waits for it: one that only ended the worker would leave the start waiting forever. */
class StartupWork(private val work: () -> Unit) {
    private val done = CountDownLatch(1)

    @Volatile
    private var error: Throwable? = null

    init {
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { run() }
    }

    private fun run() = try {
        work()
    } catch (error: Throwable) {
        this.error = error
    } finally {
        done.countDown()
    }

    /** Waits for the end of the work, throws its failure. */
    fun await() {
        done.await()
        error?.let { throw it }
    }
}
