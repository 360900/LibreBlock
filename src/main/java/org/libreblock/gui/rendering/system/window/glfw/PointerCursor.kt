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

import org.libreblock.gui.rendering.system.window.CursorModes
import org.lwjgl.system.MemoryUtil

/**
 * The cursor the window wants. GLFW uses the pointer of the seat without asking whether there is one, on Wayland it is gone once the only mouse is unplugged: what is
 * set meanwhile waits for the next pointer, which has to be locked anew as well.
 */
class PointerCursor(private val applyMode: (CursorModes) -> Unit, private val applyShape: (Long) -> Unit) {
    var present = true
        private set

    var mode = CursorModes.NORMAL
        set(value) {
            field = value
            if (present) applyMode(value)
        }

    /** A cursor of GLFW, or null for the default one. */
    var shape = MemoryUtil.NULL
        set(value) {
            field = value
            if (present) applyShape(value)
        }

    /** The pointer is about to go, or another one came. GLFW's animation leaves a window without a shape alone. */
    fun pointer(present: Boolean) {
        if (this.present == present) return
        this.present = present
        if (present) {
            applyMode(mode)
            applyShape(shape)
        } else {
            if (mode != CursorModes.NORMAL) applyMode(CursorModes.NORMAL)
            if (shape != MemoryUtil.NULL) applyShape(MemoryUtil.NULL)
        }
    }
}
