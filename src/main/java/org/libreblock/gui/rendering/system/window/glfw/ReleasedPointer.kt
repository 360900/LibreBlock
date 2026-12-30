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

package org.libreblock.gui.rendering.system.window.glfw

import de.bixilon.kmath.vec.vec2.d.Vec2d
import de.bixilon.kmath.vec.vec2.i.Vec2i

/**
 * Releasing the pointer first puts it back to where it was caught, then to the window centre. Some platforms report only the first of these moves,
 * so until the events of the release are polled, a move is taken from where the pointer really is.
 * Hiding or showing the pointer makes GLFW read where it is and leave out the event of a move that already led there. Every event that does arrive
 * keeps its place: clicks between two moves belong to the first of them.
 */
class ReleasedPointer(private val size: () -> Vec2i, private val held: () -> Boolean, private val actual: () -> Vec2d) {
    private var settling = false
    private var last: Vec2d? = null

    /** Where GLFW read the pointer when it was hidden or shown, until a move arrives or all events are polled. */
    private var read: Vec2d? = null

    /** Returns where the pointer is now: in the [centre], or wherever it was if that is null because the platform lets no window move it. */
    fun release(centre: Vec2d?): Vec2d {
        val position = actual() // waits for the window system: the next poll sees every event of the release
        settling = true
        return (centre ?: position).also { last = it }
    }

    /** The pointer was hidden or shown. */
    fun shown() {
        read = actual()
    }

    fun capture() {
        settling = false
        read = null
    }

    /** All pending events were dispatched. Returns the move that hiding or showing the pointer left out, if there is one. */
    fun polled(): Vec2d? {
        settling = false
        val position = read ?: return null
        read = null
        if (position == last || !told(position)) return null
        last = position
        return position
    }

    /** Moves outside the window are only told while a button is held. */
    private fun told(position: Vec2d): Boolean {
        val size = size()
        return held() || (position.x >= 0.0 && position.y >= 0.0 && position.x < size.x && position.y < size.y)
    }

    fun position(x: Double, y: Double): Vec2d {
        read = null // GLFW compares with this move from now on
        return (if (settling) actual() else Vec2d(x, y)).also { last = it }
    }
}
