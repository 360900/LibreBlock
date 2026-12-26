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

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.window.CursorModes
import kotlin.test.assertEquals

class PointerCursorTest {
    private val calls = ArrayList<Any>()
    private val cursor = PointerCursor({ calls += it }, { calls += it })

    private fun calls() = calls.toList().also { calls.clear() }

    @Test
    fun `everything is let go of before the pointer goes`() {
        cursor.mode = CursorModes.DISABLED
        cursor.shape = 7L
        assertEquals(listOf<Any>(CursorModes.DISABLED, 7L), calls())
        cursor.pointer(false)
        assertEquals(listOf<Any>(CursorModes.NORMAL, 0L), calls())
        cursor.pointer(true)
        assertEquals(listOf<Any>(CursorModes.DISABLED, 7L), calls())
    }

    @Test
    fun `changes without a pointer wait for the next one`() {
        cursor.mode = CursorModes.DISABLED
        cursor.pointer(false)
        calls()
        cursor.mode = CursorModes.NORMAL
        cursor.shape = 3L
        cursor.shape = 4L
        assertEquals(emptyList(), calls())
        cursor.pointer(true)
        assertEquals(listOf<Any>(CursorModes.NORMAL, 4L), calls())
    }
}
