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

/**
 * Releasing the pointer first puts it back to where it was caught, then to the window centre. Some platforms report only the first of these moves,
 * so until the events of the release are polled, a move is taken from where the pointer really is.
 */
class ReleasedPointer(private val actual: () -> Vec2d) {
    private var settling = false

    /** Returns where the pointer is now: in the [centre], or wherever it was if that is null because the platform lets no window move it. */
    fun release(centre: Vec2d?): Vec2d {
        val position = actual() // waits for the window system: the next poll sees every event of the release
        settling = true
        return centre ?: position
    }

    fun capture() {
        settling = false
    }

    /** All pending events were dispatched. */
    fun polled() {
        settling = false
    }

    fun position(x: Double, y: Double) = if (settling) actual() else Vec2d(x, y)
}
