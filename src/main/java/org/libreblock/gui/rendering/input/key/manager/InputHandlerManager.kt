/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.input.key.manager

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.key.KeyCodes.Companion.isPrintable
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

class InputHandlerManager(
    val input: InputManager,
) {
    private val context = input.context
    var handler: InputHandler? = null
        set(value) {
            if (field == value) {
                return
            }
            val previous = field
            field = value
            if ((previous == null) == (value == null)) return

            if (value == null) {
                disable()
            } else {
                enable()
            }
        }
    private var skipChar = false
    private var skipKey = false


    fun onMouse(position: Vec2f): Boolean {
        val handler = this.handler ?: return false

        handler.onMouseMove(position)
        return true
    }

    fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
        skipChar = false // the character of a key press arrives right after it: another key event means it had none
        if (skipKey) {
            skipKey = false
            return false
        }
        val handler = this.handler ?: return false
        return handler.onKey(code, change)
    }

    fun onChar(char: Int) {
        if (skipChar) {
            skipChar = false
            return
        }
        val handler = this.handler ?: return
        handler.onCharPress(char)
    }

    fun onScroll(delta: Vec2f): Boolean {
        val handler = this.handler ?: return false
        handler.onScroll(delta)

        return true
    }


    private fun enable() {
        context.window.cursorMode = CursorModes.NORMAL
        input.clear()
    }

    private fun disable() {
        if (context.session != null) input.bindings.capture(PlatformInfo.OS != OSTypes.MAC)
        if (RenderingOptions.cursorCatch) {
            context.window.cursorMode = CursorModes.DISABLED
        }
    }

    fun checkSkip(code: KeyCodes, pressed: Boolean, previous: InputHandler?) {
        val next = handler
        if (next == null || previous == next) return

        if (pressed) {
            this.skipKey = true
        }
        if (code.isPrintable()) {
            this.skipChar = true
        }
    }
}
