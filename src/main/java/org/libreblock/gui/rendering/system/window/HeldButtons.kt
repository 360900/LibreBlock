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

package org.libreblock.gui.rendering.system.window

/**
 * The mouse buttons the hand holds. GLFW reports every held button as released when the window loses the focus, but losing it releases no binding:
 * that report is dropped, and the button is released when it really is or, if no window heard of it, when the focus returns.
 */
class HeldButtons {
    private val held = LinkedHashSet<Int>()
    private val dropped = HashSet<Int>()
    private val away = LinkedHashSet<Int>()

    /** False for a release that only the lost focus made, or of a button that is not held any more. */
    fun input(button: Int, pressed: Boolean): Boolean {
        if (pressed) {
            held += button
            dropped -= button
            away -= button
            return true
        }
        if (dropped.remove(button)) return false
        away -= button
        return held.remove(button)
    }

    fun focusLost() {
        dropped += held
        away += held
    }

    /** The buttons to release now. */
    fun focusGained(): List<Int> {
        dropped.clear()
        held -= away
        return away.toList().also { away.clear() }
    }
}
