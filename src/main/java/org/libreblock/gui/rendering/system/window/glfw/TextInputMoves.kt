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

import java.util.concurrent.TimeUnit

/**
 * When the place of the text cursor is reported on Wayland: GLFW and KWin answer each other's answers, so each report adds a message that comes again with every frame
 * until the window loses the focus. The place is only needed where a composition starts, so it is not reported for each letter that is typed.
 */
class TextInputMoves {
    private var area: Any? = null
    private var moved = 0L

    /** Whether [area] is reported at [now] (nanoseconds): it stays where it is or something is composed there. */
    fun due(area: Any?, composing: Boolean, now: Long): Boolean {
        if (area != this.area) {
            this.area = area
            moved = now
        }
        return composing || now - moved >= REST
    }

    companion object {
        val REST = TimeUnit.MILLISECONDS.toNanos(300)
    }
}
