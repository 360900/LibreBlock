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

package org.libreblock.gui.rendering.frame

import java.util.concurrent.locks.LockSupport

/**
 * Sleeps through most of the wait for the display after a swap, for drivers that spin in the first call after it (also in a fence with a timeout).
 * [submit] is that call: the end of its wait tells when the next one ends. Sleeps only while the last frames did wait, and never past the shortest interval seen.
 * Many frames that need more than two thirds of the interval, the rest being for the graphics card,
 * or some that missed a refresh or came slower than without the sleep, turn it off for a while: the work then has to overlap the wait.
 */
class SwapPacer(
    private val clock: () -> Long = System::nanoTime,
    private val park: (Long) -> Unit = LockSupport::parkNanos,
    private val submit: () -> Unit,
) {
    private val intervals = LongArray(INTERVALS)
    private var count = 0
    private var released = 0L
    private var paused = PROBE
    /** The time per frame of the last pause, and its start and frames so far */
    private var period = 0L
    private var began = 0L
    private var probed = 0
    private var pause = PAUSE
    private var slept = 0
    private var load = 0

    fun swapped() {
        if (paused > 0) return probe()
        val shortest = shortest()
        val sleeps = count >= WARM_UP
        if (sleeps) {
            load = if (clock() - released > shortest / 3 * 2) load + 2 else maxOf(load - 1, 0)
            if (load > LOAD) return pause()
            sleep(released + shortest - MARGIN)
        }
        val start = clock()
        submit()
        val end = clock()
        if (end - start < WAITED) return reset() // nothing to wait for, or slept too long
        val interval = end - released
        if (sleeps && (interval > shortest + shortest / 2 || shortest > period + period / 4)) load += LOAD / 2
        if (sleeps && ++slept >= PAUSE) pause = PAUSE
        if (released != 0L) {
            if (interval > LONGEST) count = 0 else intervals[count++ % INTERVALS] = interval
        }
        released = end
    }

    private fun probe() {
        val now = clock()
        if (began == 0L) {
            began = now
            return
        }
        probed++
        if (--paused > 0) return
        period = (now - began) / probed
        reset()
    }

    private fun pause() {
        reset()
        paused = pause
        pause = minOf(pause * 2, LONGEST_PAUSE)
        slept = 0
        load = 0
    }

    fun reset() {
        count = 0
        released = 0L
        began = 0L
        probed = 0
    }

    private fun shortest(): Long {
        var shortest = Long.MAX_VALUE
        for (index in 0 until minOf(count, INTERVALS)) shortest = minOf(shortest, intervals[index])
        return shortest
    }

    private fun sleep(until: Long) {
        while (true) {
            val remaining = until - clock()
            if (remaining <= 0L || Thread.currentThread().isInterrupted) return
            park(remaining)
        }
    }

    companion object {
        const val INTERVALS = 8
        const val WARM_UP = 2
        /** Frames before the first sleep that tell the time per frame without it. */
        const val PROBE = 30
        const val LOAD = 24
        /** Frames, doubled up to the longest until as many in a row were slept well. */
        const val PAUSE = 120
        const val LONGEST_PAUSE = PAUSE * 32
        /** How long before the expected end to be awake again. */
        const val MARGIN = 1_000_000L
        const val WAITED = 100_000L
        const val LONGEST = 50_000_000L
    }
}
