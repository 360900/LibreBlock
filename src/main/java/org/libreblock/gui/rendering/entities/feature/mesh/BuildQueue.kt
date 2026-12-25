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

package org.libreblock.gui.rendering.entities.feature.mesh

import de.bixilon.kutil.collections.spliterator.async.ConcurrentSpliterator
import de.bixilon.kutil.concurrent.pool.ThreadPool
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * Collects what the renderers want built in a frame, and builds it on the workers, nearest first, until all of them together have spent [budget]:
 * the render thread has to upload what they built, however many they are. What is left asks again in the next frame.
 */
class BuildQueue(
    private val budget: Duration,
    private val workers: Int = Runtime.getRuntime().availableProcessors(),
    private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) {
    private val builds = ArrayList<Build>()

    @Volatile
    private var collecting = false

    /** Something [urgent] shows nothing or something outdated until it is built, anything else only its next animation step. */
    private class Build(val urgent: Boolean, val distance2: Double, val build: () -> Unit)

    /** From now on [submit] collects, until [work]. */
    fun collect() {
        collecting = true
    }

    /** Outside of [collect] and [work], such as for a copy drawn apart from the world's entities, [build] runs at once. */
    fun submit(distance2: Double, urgent: Boolean, build: () -> Unit) {
        if (!collecting) return build()
        val entry = Build(urgent, distance2, build)
        synchronized(builds) { builds += entry }
    }

    /** Returns how many were built; at least one of them, however long it takes. */
    fun work(): Int {
        collecting = false
        if (builds.isEmpty()) return 0
        val sorted = builds.sortedWith(ORDER)
        builds.clear()
        val threads = minOf(workers, sorted.size)
        val end = time.markNow() + budget / threads
        val next = AtomicInteger()
        val built = AtomicInteger()
        fun run() {
            while (true) {
                val index = next.getAndIncrement()
                if (index >= sorted.size || index > 0 && end.hasPassedNow()) return
                sorted[index].build()
                built.incrementAndGet()
            }
        }
        if (threads <= 1) run() else ConcurrentSpliterator(List(threads) { it }.spliterator(), priority = ThreadPool.Priorities.HIGHER).iterate { run() }
        return built.get()
    }

    private companion object {
        val ORDER = compareByDescending<Build> { it.urgent }.thenBy { it.distance2 }
    }
}
