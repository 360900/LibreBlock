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

package org.libreblock.gui.rendering.gui.mesh

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck.Companion.sameBits
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuiCacheCheckTest {
    private val stride = GuiMeshBuilder.GUIMeshStruct.floats

    private fun quad(shift: Float = 0.0f, tint: Int = -1, turn: Int = 0) = FloatArray(4 * stride).also {
        for (index in 0 until 4) {
            val corner = (index + turn) % 4
            val start = index * stride
            it[start] = (if (corner == 1 || corner == 2) 1.0f else 0.0f) + shift
            it[start + 1] = if (corner >= 2) 1.0f else 0.0f
            for (value in 4 until stride) it[start + value] = Float.fromBits(tint)
        }
    }

    @Test
    fun `equal drawings do not differ`() {
        assertEquals(-1, GuiCacheCheck.difference(quad(), quad()))
        assertEquals(-1, GuiCacheCheck.difference(quad(), quad(shift = 1.0e-5f)))
        assertEquals(-1, GuiCacheCheck.difference(quad(), quad(turn = 1)))
    }

    @Test
    fun `moved, recoloured and missing quads are found`() {
        assertEquals(0, GuiCacheCheck.difference(quad(), quad(shift = 0.01f)))
        assertEquals(4 * stride, GuiCacheCheck.difference(quad() + quad(tint = 0x7FFFFFFF), quad() + quad(tint = 0x7FFFFF55)))
        assertEquals(4 * stride, GuiCacheCheck.difference(quad() + quad(), quad()))
    }

    @Test
    fun `quads cut down to nothing are left out`() {
        val flat = quad().also { for (corner in 0 until 4) it[corner * stride + 1] = 0.5f }
        assertTrue(GuiCacheCheck.visible(quad() + flat + quad(tint = 5)).sameBits(quad() + quad(tint = 5)))
        assertEquals(0, GuiCacheCheck.visible(flat).size)
    }

    @Test
    fun `colours that are not a number are told apart`() {
        assertTrue(quad(tint = -1).sameBits(quad(tint = -1)))
        assertFalse(quad(tint = -1).sameBits(quad(tint = 0xFFFFFF55.toInt())))
        assertFalse(quad().sameBits(quad() + quad()))
    }
}
