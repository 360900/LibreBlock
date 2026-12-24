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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.glfw.GlfwUtil.standardCursor
import org.lwjgl.glfw.GLFW.GLFW_CURSOR_UNAVAILABLE
import org.lwjgl.glfw.GLFW.GLFW_FEATURE_UNAVAILABLE
import org.lwjgl.glfw.GLFW.GLFW_HAND_CURSOR
import org.lwjgl.glfw.GLFW.GLFW_IBEAM_CURSOR
import org.lwjgl.glfw.GLFW.GLFW_PLATFORM_ERROR

class GlfwCursorTest {
    private val cursors = mutableMapOf<CursorShapes, Long>()
    private val created = mutableListOf<Int>()
    private val missing = mutableListOf<CursorShapes>()

    /** A platform with an I-beam (handle 7) but no hand cursor. */
    private fun cursor(shape: CursorShapes) = cursors.standardCursor(shape, { missing += it }) { created += it; if (it == GLFW_IBEAM_CURSOR) 7L else 0L }

    @Test
    fun `a shape the platform lacks falls back to the arrow and is reported once`() {
        repeat(3) { assertEquals(0L, cursor(CursorShapes.HAND)) }
        assertEquals(listOf(GLFW_HAND_CURSOR), created)
        assertEquals(listOf(CursorShapes.HAND), missing)
    }

    @Test
    fun `available shapes are created once and the arrow never`() {
        repeat(2) { assertEquals(7L, cursor(CursorShapes.IBEAM)) }
        assertEquals(0L, cursor(CursorShapes.ARROW))
        assertEquals(listOf(GLFW_IBEAM_CURSOR), created)
        assertEquals(emptyList<CursorShapes>(), missing)
    }

    @Test
    fun `only an unavailable cursor shape is not a fatal error`() {
        assertFalse(GlfwUtil.isFatal(GLFW_CURSOR_UNAVAILABLE))
        assertFalse(GlfwUtil.isFatal(GLFW_FEATURE_UNAVAILABLE))
        assertTrue(GlfwUtil.isFatal(GLFW_PLATFORM_ERROR))
    }

    private fun modeChange(previous: CursorModes, next: CursorModes) = mutableListOf<String>().apply { GlfwUtil.changeCursorMode(previous, next, { add("centre") }) { add("mode") } }

    @Test
    fun `capturing centres the pointer before relative mode starts`() {
        assertEquals(listOf("centre", "mode"), modeChange(CursorModes.NORMAL, CursorModes.DISABLED))
        assertEquals(listOf("centre", "mode"), modeChange(CursorModes.HIDDEN, CursorModes.DISABLED))
    }

    @Test
    fun `releasing centres the pointer after relative mode ends`() {
        assertEquals(listOf("mode", "centre"), modeChange(CursorModes.DISABLED, CursorModes.NORMAL))
        assertEquals(listOf("mode", "centre"), modeChange(CursorModes.DISABLED, CursorModes.HIDDEN))
    }

    @Test
    fun `switching between visible modes leaves the pointer alone`() {
        assertEquals(listOf("mode"), modeChange(CursorModes.NORMAL, CursorModes.HIDDEN))
        assertEquals(listOf("mode"), modeChange(CursorModes.HIDDEN, CursorModes.NORMAL))
    }
}
