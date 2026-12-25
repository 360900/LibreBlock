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

/** When to ask on which output a frame is shown. Only a frame that reaches the screen has an answer: without vsync most are replaced before. */
class OutputQuery(private val clock: () -> Long = { System.nanoTime() / 1_000_000L }) {
    private var pending = false
    private var askedAt = 0L
    private var next = Long.MIN_VALUE
    private var triesUntil: Long? = null

    /** Whether to ask with the next frame; a question asked before is given up then. */
    fun ask(): Boolean {
        val now = clock()
        if (if (pending) now - askedAt < LOST else now < next) return false
        if (triesUntil == null) triesUntil = now + TRIES
        pending = true
        askedAt = now
        return true
    }

    /** The frame was [shown], or replaced by another. */
    fun answered(shown: Boolean) {
        pending = false
        val now = clock()
        if (!shown && now < triesUntil!!) return // the very next frame may be the one
        triesUntil = null
        next = now + PAUSE
    }

    companion object {
        private const val PAUSE = 250L
        private const val TRIES = 250L
        private const val LOST = 2_000L
    }
}
