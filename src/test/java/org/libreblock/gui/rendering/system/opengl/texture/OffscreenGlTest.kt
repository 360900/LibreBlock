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

package org.libreblock.gui.rendering.system.opengl.texture

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.window.glfw.GlfwPlatform
import org.lwjgl.glfw.GLFW.GLFW_ANY_PLATFORM
import org.lwjgl.glfw.GLFW.GLFW_PLATFORM_NULL
import org.opentest4j.TestAbortedException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.fail

class OffscreenGlTest {

    @Test
    fun `nothing of GLFW is called on macOS`() {
        val hints = mutableListOf<Int>()
        assertFailsWith<TestAbortedException> { OffscreenGl.use(GlfwPlatform(mac = true) { hints += it }) { fail("ran") } }
        assertEquals(emptyList<Int>(), hints)
    }

    @Test
    fun `the platform is reset when opening the window throws`() {
        val hints = mutableListOf<Int>()
        val platform = GlfwPlatform(mac = false) {
            hints += it
            if (it == GLFW_PLATFORM_NULL) throw IllegalStateException("main thread only")
        }
        assertFailsWith<IllegalStateException> { OffscreenGl.use(platform) { fail("ran") } }
        assertEquals(listOf(GLFW_PLATFORM_NULL, GLFW_ANY_PLATFORM), hints)
    }
}
