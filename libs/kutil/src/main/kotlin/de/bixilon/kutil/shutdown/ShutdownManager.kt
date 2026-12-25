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

package de.bixilon.kutil.shutdown

import de.bixilon.kutil.collections.CollectionUtil.synchronizedSetOf
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.file.watcher.FileWatcherService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

object ShutdownManager {
    private val hooks: MutableSet<Runnable> = synchronizedSetOf()
    private var initialized = false
    @Volatile var shuttingDown = false
        private set
    private val started = AtomicBoolean()
    private val finished = CountDownLatch(1)

    /** The process does not wait longer for the hooks that another thread runs. */
    private const val LIMIT_MS = 30_000L

    /** Waits until every hook ran, at most [limit] milliseconds. */
    fun await(limit: Long): Boolean = finished.await(limit, TimeUnit.MILLISECONDS)

    fun shutdown(message: String? = null, reason: AbstractShutdownReason = AbstractShutdownReason.DEFAULT) {
        if (run(message, reason)) exitProcess(reason.exitCode)
    }

    private fun run(message: String?, reason: AbstractShutdownReason): Boolean {
        if (!started.compareAndSet(false, true)) return false
        shuttingDown = true
        val message = message ?: reason.message
        if (message != null) {
            println("Shutting down: $message")
        } else {
            println("Shutting down...")
        }
        try {
            for (hook in hooks) step(hook::run)
            step(FileWatcherService::stop)
            step { DefaultThreadPool.shutdownNow() }
        } finally {
            finished.countDown()
        }
        return true
    }

    /** One that fails does not keep the others from saving. */
    private inline fun step(action: () -> Unit) = try {
        action()
    } catch (error: Throwable) {
        error.printStackTrace()
    }

    private fun init() {
        if (initialized) {
            return
        }
        Runtime.getRuntime().addShutdownHook(Thread({
            // a signal while the client closes by itself: the process ends once this thread does, the hooks must be through by then
            if (!run(null, AbstractShutdownReason.DEFAULT)) await(LIMIT_MS)
        }, "Shutdown Hook"))
        initialized = true
    }

    fun addHook(hook: Runnable) {
        if (shuttingDown) {
            throw IllegalStateException("Already shutting down!")
        }
        hooks += hook
    }

    operator fun plusAssign(hook: Runnable) = addHook(hook)

    init {
        init()
    }
}
