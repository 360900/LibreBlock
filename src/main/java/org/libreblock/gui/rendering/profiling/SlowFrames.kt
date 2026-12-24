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

package org.libreblock.gui.rendering.profiling

import de.bixilon.kutil.profiler.stack.StackedSegment
import java.lang.management.ManagementFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The [keep] slowest frames over [threshold] of a run, slowest first; enough for every spike of a long flight */
class SlowFrames(private val keep: Int = 2048, private val threshold: Duration = 20.milliseconds) {
    private val frames = ArrayList<StackedSegment>()
    private val collectors = ManagementFactory.getGarbageCollectorMXBeans()
    private var collected = 0L
    private var dirty = false
    private var written = Duration.ZERO

    /** Whether [frame] is one of the slowest so far; it is kept under the root name [name] */
    @Synchronized
    fun add(frame: StackedSegment, name: String): Boolean {
        if (frame.duration <= threshold) return false
        if (frames.size == keep && frame.duration <= frames.last().duration) return false
        val index = frames.indexOfFirst { it.duration < frame.duration }.takeIf { it >= 0 } ?: frames.size
        frames.add(index, frame.copy(name = name))
        if (frames.size > keep) frames.removeAt(keep)
        dirty = true
        return true
    }

    /** The time the garbage collectors ran since the last call, in ms */
    fun collected(): Long {
        val total = collectors.sumOf { maxOf(it.collectionTime, 0L) }
        return (total - collected).also { collected = total }
    }

    /** The kept frames if they changed and the last ones were handed out at least [INTERVAL] before [now], or all of them with [force]: writing them on every slow frame would slow the next ones down */
    @Synchronized
    fun changed(now: Duration, force: Boolean = false): List<StackedSegment>? {
        if (if (force) frames.isEmpty() else !dirty || now - written < INTERVAL) return null
        dirty = false
        written = now
        return ArrayList(frames)
    }

    companion object {
        private val INTERVAL = 30.seconds

        /** Writes [frames] as folded stacks, one root per frame, one by one: together they take more than 100 MB */
        fun write(frames: List<StackedSegment>, output: Appendable) {
            for (frame in frames) output.append(frame.toPerf())
        }
    }
}
