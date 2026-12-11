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

package org.libreblock.gui.rendering.system.window

/** Tracks whether the render thread is stuck inside window event polling */
object EventPolling {
    const val STALL_THRESHOLD = 200L

    @Volatile
    private var start = -1L

    fun millis() = System.nanoTime() / 1_000_000L

    fun poll(window: Window) {
        start = millis()
        try {
            window.pollEvents()
        } finally {
            start = -1L
        }
    }

    fun stalled(now: Long = millis()) = stalled(start, now)

    fun stalled(start: Long, now: Long) = start >= 0 && now - start > STALL_THRESHOLD
}
