/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer.runtime

import org.libreblock.singleplayer.SingleplayerCancelledException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Runs the runtime's independent requests, downloads and checks at once. */
object RuntimeTasks {
    private const val POLL_MILLIS = 20L
    private val executor = Executors.newCachedThreadPool { Thread(it, "singleplayer-runtime").apply { isDaemon = true } }

    fun <T> async(block: () -> T): CompletableFuture<T> = CompletableFuture.supplyAsync(block, executor)

    /** The result of [block], run on another thread, or what it threw. Once [cancelled] the wait ends at once; the block then ends by itself, unattended. */
    fun <T> cancellable(cancelled: () -> Boolean, block: () -> T): T {
        val task = async(block)
        while (true) {
            if (cancelled()) throw SingleplayerCancelledException()
            try {
                return task.get(POLL_MILLIS, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
            } catch (error: ExecutionException) {
                throw error.cause ?: error
            }
        }
    }

    /** Waits until every task ended, so none outlives a failure of another. */
    fun settle(futures: Collection<CompletableFuture<*>>) {
        CompletableFuture.allOf(*futures.toTypedArray()).handle { _, _ -> }.join()
    }

    /** The result, or what the task threw. */
    fun <T> CompletableFuture<T>.await(): T = try {
        join()
    } catch (error: CompletionException) {
        throw error.cause ?: error
    }
}
