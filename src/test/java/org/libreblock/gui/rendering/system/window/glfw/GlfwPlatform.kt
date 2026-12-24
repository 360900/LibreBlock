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

import de.bixilon.kutil.latch.SimpleLatch
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.Platform

/** Chooses the platform of GLFW for one test and resets it whatever happens. macOS takes GLFW calls only on the main thread, which runs no tests: they are skipped there. */
class GlfwPlatform(
    private val mac: Boolean = Platform.get() == Platform.MACOSX,
    private val hint: (Int) -> Unit = { glfwInitHint(GLFW_PLATFORM, it) },
) {

    /** Runs [action] with the function that chooses the platform of the next `glfwInit` */
    fun use(action: (select: (Int) -> Unit) -> Unit) {
        assumeFalse(mac, "GLFW needs the main thread on macOS")
        settle()
        try {
            action(hint)
        } finally {
            hint(GLFW_ANY_PLATFORM)
        }
    }

    private companion object {
        /** [GlfwWindow] starts GLFW on a pool thread once the class is loaded, by whichever test: two threads in `glfwInit` damage the heap. */
        fun settle() {
            val type = Class.forName("org.libreblock.gui.rendering.system.window.glfw.GlfwWindow")
            (type.getDeclaredField("initLatch").apply { isAccessible = true }.get(null) as SimpleLatch).await()
            glfwTerminate()
        }
    }
}
