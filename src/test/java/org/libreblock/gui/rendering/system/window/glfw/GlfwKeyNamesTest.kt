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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.libreblock.config.key.InputKey
import org.libreblock.config.key.InputKey.Companion.displayName
import org.libreblock.config.key.KeyCodes
import org.lwjgl.glfw.GLFW.GLFW_KEY_C

class GlfwKeyNamesTest {
    private val scancodes = mapOf(GLFW_KEY_C to 54)
    private val asked = mutableListOf<Int>()

    private fun layoutName(code: KeyCodes) = GlfwUtil.layoutName(code, { scancodes[it] ?: -1 }) { asked += it; if (it == GLFW_KEY_C) "c" else null }

    @Test
    fun `keys with a scancode are named by the layout`() {
        assertEquals("c", layoutName(KeyCodes.KEY_C))
        assertEquals(listOf(GLFW_KEY_C), asked)
    }

    @Test
    fun `keys without a scancode are not named by the layout but by their translated name`() {
        assertNull(layoutName(KeyCodes.KEY_WORLD_1))
        assertEquals(emptyList<Int>(), asked)
        assertEquals("World 1", InputKey.of(KeyCodes.KEY_WORLD_1).displayName(null) { if (it == "key.keyboard.world.1") "World 1" else null })
    }

    @Test
    fun `mouse buttons are never named by the layout`() {
        assertNull(layoutName(KeyCodes.MOUSE_BUTTON_LEFT))
        assertEquals(emptyList<Int>(), asked)
    }
}
