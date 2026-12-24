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

package org.libreblock.gui.rendering

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** One join, from the connection to the first world frame: the time of each preparation step on the render thread and on the other threads, and the frames in between. */
class JoinTimings(private val start: Long = System.nanoTime()) {
    private val render = LinkedHashMap<String, Long>()
    private val other = LinkedHashMap<String, Long>()
    private var frames = 0
    private val slow = ArrayList<String>()
    private var longest = 0L
    private var last = 0L

    private val marks = ArrayList<String>()

    /** The loading screen is closed: the next frame is the first world frame */
    @Volatile
    var ready = false

    fun mark(name: String) = synchronized(marks) { marks += "$name ${ms(System.nanoTime() - start)}" }

    fun <T> step(name: String, render: Boolean, action: () -> T): T {
        val begin = System.nanoTime()
        try {
            return action()
        } finally {
            val time = System.nanoTime() - begin
            synchronized(this.render) { (if (render) this.render else other).merge(name, time, Long::plus) }
        }
    }

    /** Records a frame that ended at [now]; true once [world] (the first world frame) ends the measurement, or a join that never got there gives up. */
    fun frame(now: Long, world: Boolean): Boolean {
        if (now - start > TIMEOUT) return true
        if (last != 0L) {
            val time = now - last
            frames++
            if (time > SLOW) slow += "${ms(last - start)}+${ms(time)}"
            if (time > longest) longest = time
        }
        last = now
        if (!world) return false
        Log.log(LogMessageType.RENDERING, LogLevels.INFO) { summary(now) }
        return true
    }

    fun summary(now: Long = System.nanoTime()): String {
        return "Join: first world frame after ${ms(now - start)} ms (${synchronized(marks) { marks.joinToString() }}), $frames frames, longest ${ms(longest)} ms, over ${ms(SLOW)} ms (start+length): ${slow.joinToString(" ")}; ${steps()}"
    }

    /** The time of every step by thread */
    fun steps(): String {
        val (thread, others) = synchronized(render) { format(render) to format(other) }
        return "render thread: $thread; other threads: $others"
    }

    private fun format(steps: Map<String, Long>) = steps.entries.joinToString { "${it.key} ${ms(it.value)}" } + " (total ${ms(steps.values.sum())})"

    private fun ms(nanos: Long) = nanos / 1_000_000L

    private companion object {
        const val SLOW = 50_000_000L
        const val TIMEOUT = 120_000_000_000L
    }
}
