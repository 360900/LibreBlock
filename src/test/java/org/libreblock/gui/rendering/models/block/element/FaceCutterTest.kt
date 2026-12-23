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

package org.libreblock.gui.rendering.models.block.element

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class FaceCutterTest {
    private val positions = floatArrayOf(-1.0f, 2.0f, 1.0f, -1.0f, -1.0f, 1.0f, 2.0f, -1.0f, 1.0f, 2.0f, 2.0f, 1.0f)

    private fun uv(u0: Float, v0: Float, u1: Float, v1: Float) = floatArrayOf(u0, v0, u0, v1, u1, v1, u1, v0)

    @Test
    fun `a quad inside of its sprite is not cut`() {
        val uv = uv(0.0f, 0.0f, 1.0f, 1.001f)
        val part = FaceCutter.cut(positions, uv).single()
        assertSame(positions, part.positions)
        assertSame(uv, part.uv)
        assertNull(part.cut)
    }

    @Test
    fun `a quad around its sprite has nine parts`() {
        val parts = FaceCutter.cut(positions, uv(-1.0f, -1.0f, 2.0f, 2.0f))
        assertEquals(9, parts.size)
        for (part in parts) {
            for (corner in 0 until 4) {
                assertEquals(part.positions[corner * 3].coerceIn(0.0f, 1.0f), part.uv[corner * 2], 0.0001f)
                assertEquals((1.0f - part.positions[corner * 3 + 1]).coerceIn(0.0f, 1.0f), part.uv[corner * 2 + 1], 0.0001f)
            }
        }
    }

    @Test
    fun `mirrored and turned coordinates`() {
        val parts = FaceCutter.cut(positions, floatArrayOf(2.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 2.0f, 1.0f).also { it[2] = -1.0f; it[4] = -1.0f })
        assertEquals(3, parts.size)
        for (part in parts) {
            for (corner in 0 until 4) {
                assertEquals(part.positions[corner * 3 + 1].coerceIn(0.0f, 1.0f), part.uv[corner * 2], 0.0001f)
                assertEquals((part.positions[corner * 3] + 1.0f) / 3.0f, part.uv[corner * 2 + 1], 0.0001f)
            }
        }
    }

    @Test
    fun `parts share the light of the whole quad`() {
        val light = intArrayOf(0, 0, 240 or (120 shl 16), 240 or (120 shl 16))
        val part = FaceCutter.cut(positions, uv(-1.0f, 0.0f, 2.0f, 1.0f))[1]
        assertEquals(listOf(80, 80, 160, 160), (0 until 4).map { part.cut!!.interpolate(light, it) and 0xFFFF })
        assertEquals(listOf(40, 40, 80, 80), (0 until 4).map { part.cut!!.interpolate(light, it) shr 16 })
    }
}
