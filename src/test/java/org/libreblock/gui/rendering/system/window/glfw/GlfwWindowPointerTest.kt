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
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.WindowEventOrder

class GlfwWindowPointerTest {
    private class Fixture {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        val window = GlfwWindow(context)
        var actual = Vec2d(10.0, 10.0)
        val pointer = ReleasedPointer({ Vec2i(854, 480) }, { false }) { actual }

        init {
            GlfwWindow::class.java.getDeclaredField("cursor").apply { isAccessible = true }.set(window, PointerCursor({}, {}))
            GlfwWindow::class.java.getDeclaredField("releasedPointer").apply { isAccessible = true }.set(window, pointer)
        }

        private val move = GlfwWindow::class.java.getDeclaredMethod("onMouseMove", Long::class.javaPrimitiveType, Double::class.javaPrimitiveType, Double::class.javaPrimitiveType).apply { isAccessible = true }
        private val focus = GlfwWindow::class.java.getDeclaredMethod("onFocusChange", Long::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }

        fun move(x: Double, y: Double) = move.invoke(window, -1L, x, y)

        fun cursor(x: Double, y: Double) = pointer.position(x, y).let { move(it.x, it.y) }

        fun focus(focused: Boolean) = focus.invoke(window, -1L, focused)

        fun events(): List<MouseMoveEvent> {
            val order = GlfwWindow::class.java.getDeclaredField("events").apply { isAccessible = true }.get(window)
            val waiting = WindowEventOrder::class.java.getDeclaredField("waiting").apply { isAccessible = true }.get(order) as MutableCollection<*>
            return waiting.filterIsInstance<MouseMoveEvent>().also { waiting.clear() }
        }
    }

    @Test
    fun `a move recovered after showing the pointer keeps its delta`() {
        for ((from, next) in listOf(CursorModes.NORMAL to CursorModes.HIDDEN, CursorModes.HIDDEN to CursorModes.NORMAL)) {
            val fixture = Fixture()
            fixture.window.cursorMode = from
            fixture.move(10.0, 10.0)
            assertEquals(Vec2f.EMPTY, fixture.events().single().delta)
            fixture.actual = Vec2d(84.0, 318.0)
            fixture.window.cursorMode = next
            val recovered = fixture.pointer.polled()!!
            fixture.move(recovered.x, recovered.y)
            val event = fixture.events().single()
            assertEquals(Vec2f(84.0f, 318.0f), event.position, "$from to $next")
            assertEquals(Vec2f(74.0f, 308.0f), event.delta, "$from to $next")
        }
    }

    @Test
    fun `releasing a captured pointer reports the centre and drops its restored move`() {
        for (next in listOf(CursorModes.NORMAL, CursorModes.HIDDEN)) {
            val fixture = Fixture()
            fixture.actual = Vec2d(10.0, 10.0)
            fixture.window.cursorMode = CursorModes.DISABLED
            fixture.cursor(-20.0, 900.0)
            fixture.events()
            fixture.actual = Vec2d(427.0, 240.0)
            fixture.window.cursorMode = next
            val released = fixture.events().single()
            assertEquals(Vec2f(427.0f, 240.0f), released.position, "to $next")
            assertEquals(Vec2f.EMPTY, released.delta, "to $next")
            fixture.cursor(10.0, 10.0)
            val restored = fixture.events().single()
            assertEquals(Vec2f(427.0f, 240.0f), restored.position, "to $next")
            assertEquals(Vec2f.EMPTY, restored.delta, "to $next")
        }
    }

    @Test
    fun `a captured pointer reads its restore place again after a focus change`() {
        val fixture = Fixture()
        fixture.actual = Vec2d(10.0, 10.0)
        fixture.window.cursorMode = CursorModes.DISABLED
        fixture.actual = Vec2d(200.0, 100.0)
        fixture.focus(true)
        fixture.actual = Vec2d(427.0, 240.0)
        fixture.window.cursorMode = CursorModes.NORMAL
        fixture.events()
        fixture.cursor(200.0, 100.0)
        val restored = fixture.events().single()
        assertEquals(Vec2f(427.0f, 240.0f), restored.position)
        assertEquals(Vec2f.EMPTY, restored.delta)
    }
}
