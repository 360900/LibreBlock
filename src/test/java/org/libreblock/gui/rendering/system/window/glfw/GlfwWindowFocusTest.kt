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

import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.WindowEventOrder
import org.lwjgl.glfw.GLFW.*

/** Losing the focus releases no binding: GLFW reports a release of every held button right after it. */
class GlfwWindowFocusTest {
    private val window = GlfwWindow(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext)
    private val int = Int::class.javaPrimitiveType!!
    private val long = Long::class.javaPrimitiveType!!
    private val button = GlfwWindow::class.java.getDeclaredMethod("onMouseKeyInput", long, int, int, int).apply { isAccessible = true }
    private val focus = GlfwWindow::class.java.getDeclaredMethod("onFocusChange", long, Boolean::class.javaPrimitiveType).apply { isAccessible = true }

    private fun button(button: Int, action: Int) = this.button.invoke(window, -1L, button, action, 0)
    private fun focus(focused: Boolean) = focus.invoke(window, -1L, focused)

    /** The input events since the last call. */
    private fun input(): List<Pair<KeyCodes, KeyChangeTypes>> {
        val order = GlfwWindow::class.java.getDeclaredField("events").apply { isAccessible = true }.get(window)
        val waiting = WindowEventOrder::class.java.getDeclaredField("waiting").apply { isAccessible = true }.get(order) as MutableCollection<*>
        return waiting.filterIsInstance<KeyInputEvent>().map { it.code to it.change }.also { waiting.clear() }
    }

    @Test
    fun `a held mouse button stays down when the focus goes and is released by the hand`() {
        button(GLFW_MOUSE_BUTTON_RIGHT, GLFW_PRESS)
        assertEquals(listOf(KeyCodes.MOUSE_BUTTON_RIGHT to KeyChangeTypes.PRESS), input())
        focus(false)
        button(GLFW_MOUSE_BUTTON_RIGHT, GLFW_RELEASE)
        assertEquals(emptyList<Any>(), input())

        button(GLFW_MOUSE_BUTTON_RIGHT, GLFW_RELEASE)
        assertEquals(listOf(KeyCodes.MOUSE_BUTTON_RIGHT to KeyChangeTypes.RELEASE), input())
        focus(true)
        assertEquals(emptyList<Any>(), input())
    }

    @Test
    fun `a button let go in another window is released when the focus returns`() {
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        focus(false)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        input()
        focus(true)
        assertEquals(listOf(KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.RELEASE), input())

        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        assertEquals(listOf(KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.PRESS, KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.RELEASE), input())
    }

    @Test
    fun `a click that gives the focus is not released by it`() {
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        focus(true)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        assertEquals(listOf(KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.PRESS, KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.RELEASE), input())
    }

    @Test
    fun `a button held through a short loss of the focus is released once`() {
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        focus(false)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        focus(true)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        assertEquals(listOf(KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.PRESS, KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.RELEASE), input())
    }
}
