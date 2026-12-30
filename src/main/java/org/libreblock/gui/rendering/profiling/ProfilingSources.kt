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

package org.libreblock.gui.rendering.profiling

import de.bixilon.kutil.concurrent.queue.Queue
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** The live task loops and ordered executors the profiling capture samples. */
object ProfilingSources {
    class Source(val name: String, val category: String, val suffix: String, owner: Any, private val value: (Any) -> Int, private val alive: (Any) -> Boolean = { true }) {
        private val owner = WeakReference(owner)
        val column get() = "$name-$suffix"

        private fun live(): Any? = owner.get()?.takeIf(alive)

        fun sample(): Int? = live()?.let(value)

        fun isLive() = live() != null
    }

    private val sources = CopyOnWriteArrayList<Source>()

    fun taskLoop(name: String, queue: Queue) = add(Source(name, ProfilingCapture.EVENT_LOOPS, "pending-tasks", queue, { (it as Queue).size }))

    fun orderedExecutor(name: String, executor: ExecutorService) = add(Source(name, ProfilingCapture.CONSECUTIVE_EXECUTORS, "queue-size", executor, { (it as? ThreadPoolExecutor)?.queue?.size ?: 0 }, { !(it as ExecutorService).isShutdown }))

    fun newSingleThreadExecutor(name: String, factory: ThreadFactory): ExecutorService {
        val executor = ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS, LinkedBlockingQueue(), factory).apply { allowCoreThreadTimeOut(true) }
        orderedExecutor(name, executor)
        return executor
    }

    private fun add(source: Source): Source {
        sources.removeIf { !it.isLive() }
        sources += source
        return source
    }

    fun snapshot(): List<Source> {
        sources.removeIf { !it.isLive() }
        return sources.filter { it.isLive() }
    }
}
