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

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.libreblock.gui.rendering.system.window.glfw.GlfwPlatform
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.system.MemoryUtil.NULL

/** An OpenGL context without a visible window: without any display if the driver can do that, else with a hidden window. The test is skipped if there is none. */
object OffscreenGl {
    fun use(platform: GlfwPlatform = GlfwPlatform(), action: () -> Unit) = platform.use { select ->
        val window = open(GLFW_PLATFORM_NULL, select) ?: open(GLFW_ANY_PLATFORM, select)
        assumeTrue(window != null, "No OpenGL context")
        try {
            glfwMakeContextCurrent(window!!)
            GL.createCapabilities()
            action()
        } finally {
            GL.setCapabilities(null)
            close(window!!)
        }
    }

    private fun open(platform: Int, select: (Int) -> Unit): Long? {
        select(platform)
        if (!glfwInit()) return null
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
        if (platform == GLFW_PLATFORM_NULL) glfwWindowHint(GLFW_CONTEXT_CREATION_API, GLFW_EGL_CONTEXT_API)
        val window = glfwCreateWindow(16, 16, "LibreBlock", NULL, NULL)
        if (window != NULL) return window
        glfwTerminate()
        return null
    }

    private fun close(window: Long) {
        glfwMakeContextCurrent(NULL)
        glfwDestroyWindow(window)
        glfwTerminate()
    }
}
