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

package org.libreblock.assets

import java.util.concurrent.atomic.AtomicInteger

class AssetsProgress {
    private val totalCount = AtomicInteger()
    private val doneCount = AtomicInteger()
    @Volatile
    var finished = false
        private set
    private val waiting = ArrayList<() -> Unit>()

    val total get() = totalCount.get()
    val done get() = doneCount.get()
    val fraction get() = if (total == 0) 0.0f else (done.toFloat() / total).coerceIn(0.0f, 1.0f)

    fun addTotal(count: Int) = totalCount.addAndGet(count)
    fun step() = doneCount.incrementAndGet()
    fun finish() {
        val ready = synchronized(waiting) {
            finished = true
            waiting.toList().also { waiting.clear() }
        }
        ready.forEach { it() }
    }

    /** Runs [action] on the finishing thread, or right away when already finished. */
    fun onFinish(action: () -> Unit) {
        synchronized(waiting) { if (!finished) { waiting += action; return } }
        action()
    }
}
