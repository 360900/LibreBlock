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
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.WindowEventOrder
import org.lwjgl.glfw.GLFW.*

/** A Wayland device that goes away while held leaves no release behind. */
class GlfwWindowDeviceLossTest {
    private val window = GlfwWindow(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext)
    private val int = Int::class.javaPrimitiveType!!
    private val long = Long::class.javaPrimitiveType!!
    private val button = GlfwWindow::class.java.getDeclaredMethod("onMouseKeyInput", long, int, int, int).apply { isAccessible = true }
    private val key = GlfwWindow::class.java.getDeclaredMethod("onKeyInput", long, int, int, int, int).apply { isAccessible = true }
    private val char = GlfwWindow::class.java.getDeclaredMethod("onCharInput", long, int).apply { isAccessible = true }
    private val pointer = GlfwWindow::class.java.getDeclaredMethod("onWaylandPointer", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
    private val keyboard = GlfwWindow::class.java.getDeclaredMethod("onWaylandKeyboard", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
    private val realKey = GlfwWindow::class.java.getDeclaredMethod("onWaylandKey", int, Boolean::class.javaPrimitiveType).apply { isAccessible = true }

    private fun button(button: Int, action: Int) = this.button.invoke(window, -1L, button, action, 0)
    private fun key(key: Int, action: Int, scancode: Int = 0) = this.key.invoke(window, -1L, key, scancode, action, 0)
    private fun char(char: Int) = this.char.invoke(window, -1L, char)
    private fun pointer(present: Boolean) = pointer.invoke(window, present)
    private fun keyboard(present: Boolean) = keyboard.invoke(window, present)
    private fun realKey(scancode: Int, pressed: Boolean) = realKey.invoke(window, scancode, pressed)

    private fun input(): List<Pair<KeyCodes, KeyChangeTypes>> {
        val order = GlfwWindow::class.java.getDeclaredField("events").apply { isAccessible = true }.get(window)
        val waiting = WindowEventOrder::class.java.getDeclaredField("waiting").apply { isAccessible = true }.get(order) as MutableCollection<*>
        return waiting.filterIsInstance<KeyInputEvent>().map { it.code to it.change }.also { waiting.clear() }
    }

    private fun input(vararg expected: Pair<KeyCodes, KeyChangeTypes>) {
        assertEquals(expected.toList(), input())
    }

    private fun events(): List<Any?> {
        val order = GlfwWindow::class.java.getDeclaredField("events").apply { isAccessible = true }.get(window)
        val waiting = WindowEventOrder::class.java.getDeclaredField("waiting").apply { isAccessible = true }.get(order) as MutableCollection<*>
        return waiting.map {
            when (it) {
                is KeyInputEvent -> it.code to it.change
                is CharInputEvent -> "char ${it.char}"
                else -> it
            }
        }.also { waiting.clear() }
    }

    @Test
    fun `a keyboard that goes releases the keys it held`() {
        key(GLFW_KEY_W, GLFW_PRESS, 17)
        key(GLFW_KEY_LEFT_SHIFT, GLFW_PRESS, 42)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        input()
        keyboard(false)
        input(
            KeyCodes.KEY_W to KeyChangeTypes.RELEASE,
            KeyCodes.KEY_LEFT_SHIFT to KeyChangeTypes.RELEASE,
        )
        key(GLFW_KEY_W, GLFW_RELEASE, 17)
        input()
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        input(KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.RELEASE)
        keyboard(true)
        input()
        key(GLFW_KEY_W, GLFW_PRESS, 17)
        input(KeyCodes.KEY_W to KeyChangeTypes.PRESS)
    }

    @Test
    fun `a keyboard and a pointer that both go release their own held inputs`() {
        key(GLFW_KEY_W, GLFW_PRESS, 17)
        key(GLFW_KEY_LEFT_SHIFT, GLFW_PRESS, 42)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        button(GLFW_MOUSE_BUTTON_RIGHT, GLFW_PRESS)
        input()
        pointer(false)
        input(
            KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.RELEASE,
            KeyCodes.MOUSE_BUTTON_RIGHT to KeyChangeTypes.RELEASE,
        )
        keyboard(false)
        input(
            KeyCodes.KEY_W to KeyChangeTypes.RELEASE,
            KeyCodes.KEY_LEFT_SHIFT to KeyChangeTypes.RELEASE,
        )
        pointer(true)
        keyboard(true)
        input()
        key(GLFW_KEY_W, GLFW_RELEASE, 17)
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        input()
    }

    @Test
    fun `a pointer that goes releases the buttons it held`() {
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        button(GLFW_MOUSE_BUTTON_RIGHT, GLFW_PRESS)
        key(GLFW_KEY_W, GLFW_PRESS, 17)
        input()
        pointer(false)
        input(
            KeyCodes.MOUSE_BUTTON_LEFT to KeyChangeTypes.RELEASE,
            KeyCodes.MOUSE_BUTTON_RIGHT to KeyChangeTypes.RELEASE,
        )
        button(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
        input()
        key(GLFW_KEY_W, GLFW_RELEASE, 17)
        input(KeyCodes.KEY_W to KeyChangeTypes.RELEASE)
    }

    @Test
    fun `repeats keep a key held until its device goes`() {
        key(GLFW_KEY_W, GLFW_REPEAT, 17)
        input()
        keyboard(false)
        input(KeyCodes.KEY_W to KeyChangeTypes.RELEASE)
    }

    @Test
    fun `repeats and chars of a key held before the keyboard went wait for a real press`() {
        key(GLFW_KEY_W, GLFW_PRESS, 17)
        char(119)
        assertEquals(listOf<Any>(KeyCodes.KEY_W to KeyChangeTypes.PRESS, "char 119"), events())
        keyboard(false)
        input(KeyCodes.KEY_W to KeyChangeTypes.RELEASE)
        key(GLFW_KEY_W, GLFW_REPEAT, 17)
        char(119)
        input()
        keyboard(true)
        input()
        key(GLFW_KEY_W, GLFW_REPEAT, 17)
        char(119)
        input()
        realKey(17, true)
        key(GLFW_KEY_W, GLFW_REPEAT, 17)
        char(119)
        assertEquals(listOf<Any>(KeyCodes.KEY_W to KeyChangeTypes.PRESS, "char 119"), events())
        key(GLFW_KEY_W, GLFW_REPEAT, 17)
        char(119)
        assertEquals(listOf<Any>(KeyCodes.KEY_W to KeyChangeTypes.REPEAT, "char 119"), events())
        key(GLFW_KEY_W, GLFW_RELEASE, 17)
        input(KeyCodes.KEY_W to KeyChangeTypes.RELEASE)
    }

    @Test
    fun `a release the library sends after the device went clears the stale key`() {
        key(GLFW_KEY_W, GLFW_PRESS, 17)
        input()
        keyboard(false)
        input(KeyCodes.KEY_W to KeyChangeTypes.RELEASE)
        key(GLFW_KEY_W, GLFW_RELEASE, 17)
        input()
        keyboard(true)
        key(GLFW_KEY_W, GLFW_REPEAT, 17)
        input(KeyCodes.KEY_W to KeyChangeTypes.REPEAT) // the stale marker is gone, so a repeat is a repeat again
        key(GLFW_KEY_W, GLFW_RELEASE, 17)
        input(KeyCodes.KEY_W to KeyChangeTypes.RELEASE)
    }

    @Test
    fun `an unmapped key is never dropped and belongs to the keyboard`() {
        key(GLFW_KEY_UNKNOWN, GLFW_PRESS, 99)
        input(KeyCodes.UNKNOWN to KeyChangeTypes.PRESS)
        pointer(false)
        input()
        keyboard(false)
        input(KeyCodes.UNKNOWN to KeyChangeTypes.RELEASE)
        keyboard(true)
        realKey(99, true)
        key(GLFW_KEY_UNKNOWN, GLFW_REPEAT, 99)
        input(KeyCodes.UNKNOWN to KeyChangeTypes.PRESS)
        key(GLFW_KEY_UNKNOWN, GLFW_RELEASE, 99)
        input(KeyCodes.UNKNOWN to KeyChangeTypes.RELEASE)
    }
}
