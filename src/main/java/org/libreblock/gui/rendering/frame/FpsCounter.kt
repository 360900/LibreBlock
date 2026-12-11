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

package org.libreblock.gui.rendering.frame

class FpsCounter {
    var fps = 0
        private set
    var frameCount = 0
        private set
    var lastWindowMs = 0L
    var lastFrameNanos = 0L
    var lastFrameDurationNanos = 0L
        private set

    fun onFrameEnd(nowNanos: Long, nowMs: Long) {
        frameCount++
        val duration = nowNanos - lastFrameNanos
        lastFrameNanos = nowNanos
        lastFrameDurationNanos = duration

        while (nowMs >= lastWindowMs + WINDOW_MS) {
            fps = frameCount
            lastWindowMs += WINDOW_MS
            frameCount = 0
        }
    }

    companion object {
        const val WINDOW_MS = 1000L
    }
}
