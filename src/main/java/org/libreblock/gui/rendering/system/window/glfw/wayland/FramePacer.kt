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

package org.libreblock.gui.rendering.system.window.glfw.wayland

/**
 * Keeps frames in step with the screen. A hidden or covered window gets no frame callbacks, and a driver that waits for one stops the thread that also ticks
 * the game and handles events; here a missing callback only slows the frames down.
 */
class FramePacer(private val request: () -> Unit, private val await: (millis: Int) -> Boolean, private val clock: () -> Long = { System.nanoTime() / 1_000_000L }) {
    private var pending = false
    private var shownAt = 0L
    private var requestedAt = 0L
    private var patience = PATIENCE

    /** The screen took the last frame. */
    fun shown() {
        pending = false
        shownAt = clock()
        patience = PATIENCE
    }

    /** The window may be on the screen again: a callback still missing is asked for with the next frame that waits in vain. */
    fun retry() {
        patience = 0L
    }

    /** Before each buffer swap: waits until the last frame was on the screen for [interval] refreshes of [refreshRate] and asks for the next callback. */
    fun frame(interval: Int = 1, refreshRate: Int = 0) {
        val end = clock() + HIDDEN_FRAME
        while (pending) {
            val left = end - clock()
            if (left > 0L && await(left.toInt())) continue
            // a compositor may have lost the callback, but keeps all it did not lose until the window is shown
            if (clock() - requestedAt >= patience) {
                patience = (patience * 2L).coerceIn(PATIENCE, MAX_PATIENCE)
                ask()
            }
            return
        }
        if (interval > 1) hold(minOf(end, due(interval, refreshRate)))
        ask()
    }

    /**
     * The callback comes with a refresh and the frame is shown at the one after the swap: that is made in the middle between two, where neither is missed. A
     * screen that waits for the frame instead (adaptive sync) would be early by that half, there the last swap counts.
     */
    private fun due(interval: Int, refreshRate: Int): Long {
        val period = 1000.0 / (if (refreshRate > 0) refreshRate else DEFAULT_REFRESH_RATE)
        return maxOf(shownAt + ((interval - 0.5) * period).toLong(), requestedAt + (interval * period).toLong() - 1L)
    }

    private fun hold(until: Long) {
        while (true) {
            val left = until - clock()
            if (left <= 0L || !await(left.toInt())) return
        }
    }

    private fun ask() {
        pending = true
        requestedAt = clock()
        request()
    }

    companion object {
        /** Milliseconds per frame of a window that is not shown, as when minimised. Longer swap intervals end there too. */
        const val HIDDEN_FRAME = 100L

        private const val PATIENCE = 2_000L
        private const val MAX_PATIENCE = 64_000L
        private const val DEFAULT_REFRESH_RATE = 60
    }
}
