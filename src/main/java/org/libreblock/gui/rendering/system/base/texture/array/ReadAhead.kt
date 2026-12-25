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

package org.libreblock.gui.rendering.system.base.texture.array

import java.util.concurrent.CompletableFuture

/**
 * Runs [read] on other threads for every index of [sizes], ahead of [take], which returns the results in order.
 * The results that are not used up yet take at most [maxBytes] together; a larger one is read once nothing else is held.
 */
class ReadAhead<T>(
    private val sizes: List<Long>,
    private val maxBytes: Long,
    private val read: (Int) -> T,
) {
    private val pending = ArrayDeque<CompletableFuture<T>>()
    private var next = 0
    private var taken = 0
    private var released = 0

    /** The size of the results being read, waiting or handed out by the last [take] */
    var held = 0L
        private set

    init {
        fill()
    }

    private fun fill() {
        while (next < sizes.size && (held == 0L || held + sizes[next] <= maxBytes)) {
            val index = next++
            held += sizes[index]
            pending += CompletableFuture.supplyAsync { read(index) }
        }
    }

    /** The next result; the caller is done with the previous one */
    fun take(): T {
        release()
        taken++
        return pending.removeFirst().join()
    }

    /** Whether [take] would not wait; the caller is done with the previous result */
    val ready: Boolean get() {
        release()
        return pending.firstOrNull()?.isDone != false
    }

    /** Waits until [ready], a failure is left to [take] */
    fun await() {
        release()
        pending.firstOrNull()?.handle { _, _ -> }?.join()
    }

    private fun release() {
        if (released == taken) return
        released = taken
        held -= sizes[taken - 1]
        fill()
    }
}
