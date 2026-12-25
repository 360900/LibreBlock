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

package org.libreblock.gui.rendering.textures.atlas

import org.libreblock.util.Cleanup
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.atomic.AtomicReference

object ParallelLoad {

    /**
     * Maps [items] on the common pool. The first error skips the remaining items and is thrown once every running one ended, so nothing keeps loading or holding memory behind a failed load.
     * It is wrapped to say what failed ([failed]) and why, except running out of memory: that is no fault of the item, and the main loop recovers from it.
     */
    fun <T, R> map(items: Collection<T>, failed: (T) -> String, action: (T) -> R): List<R> {
        val failure = AtomicReference<Throwable>()
        val results = items.toList().parallelStream().map { item ->
            if (failure.get() != null) return@map null
            try {
                Result(action(item))
            } catch (error: Throwable) {
                failure.compareAndSet(null, error as? OutOfMemoryError ?: IllegalStateException("${failed(item)}: $error", error))
                null
            }
        }.toList()
        failure.get()?.let { throw it }
        return results.map { it!!.value }
    }

    /** Runs [action] here and [others] on the common pool, and returns once all ended; the first error is thrown then, later ones are suppressed in it. */
    fun run(action: () -> Unit, vararg others: () -> Unit) {
        val running = others.map { CompletableFuture.runAsync(it) }
        val cleanup = Cleanup()
        cleanup.step(action)
        for (other in running) cleanup.step {
            try {
                other.join()
            } catch (error: CompletionException) {
                throw error.cause ?: error
            }
        }
        cleanup.finish()
    }

    private class Result<R>(val value: R)
}
