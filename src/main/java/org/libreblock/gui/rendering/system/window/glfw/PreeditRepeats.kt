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

import org.libreblock.gui.rendering.gui.widgets.Composition
import org.lwjgl.system.MemoryUtil

/**
 * GLFW repeats the last pre-edit text on Wayland with every answer of the compositor, also when the composition is over. It repeats it from the same memory, which
 * only a new report of the input method writes: a text that was handled is marked there. GLFW also answers each report, to which some input methods send the same text
 * once more. That is no news as long as it is shown; after it was accepted, an equal text is a new composition.
 */
class PreeditRepeats {
    private var last: Composition? = null

    /** Whether a composition is shown. */
    var shown = false
        private set

    /** Whether the [count] characters at [string] were handled before; they can not be read then. */
    fun repeated(count: Int, string: Long) = count > 0 && MemoryUtil.memGetInt(string) == HANDLED

    /** Marks the characters, after they were read. */
    fun handled(count: Int, string: Long) {
        if (count > 0) MemoryUtil.memPutInt(string, HANDLED)
    }

    /** Whether [composition], which is news, changes what is shown. */
    fun preedit(composition: Composition?): Boolean {
        if (composition == last && (composition == null || shown)) return false
        last = composition
        shown = composition != null
        return true
    }

    /** Text was accepted, which ends the composition. */
    fun char() {
        shown = false
    }

    /** A key came through, which the input method keeps while it composes. Returns whether that ends a composition still shown. */
    fun key(): Boolean = shown.also { shown = false }

    /** The window lost the focus, which ends a composition without a report. Returns whether there was one. */
    fun focusLost() = key()

    companion object {
        /** No character. */
        private const val HANDLED = -1
    }
}
