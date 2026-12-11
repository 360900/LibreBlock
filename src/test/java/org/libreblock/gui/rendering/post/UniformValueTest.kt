/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.post.UniformType.*
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** Test vectors of rendering/post-effects, uniform packing, SamplerInfo and globals (rules 14 to 16). */
class UniformValueTest {

    private fun layout(vararg types: UniformType) = UniformValue.offsets(types.toList()).toList() to UniformValue.size(types.toList())

    @Test
    fun `block layouts`() {
        assertEquals(listOf(0, 8) to 12, layout(VEC2, FLOAT))
        assertEquals(listOf(0, 16, 32) to 44, layout(VEC3, VEC3, VEC3))
        assertEquals(listOf(0, 8, 16) to 20, layout(VEC2, VEC2, FLOAT))
        assertEquals(listOf(0, 16) to 28, layout(FLOAT, VEC3))
        assertEquals(listOf(0, 16) to 80, layout(FLOAT, MATRIX4X4))
        assertEquals(listOf(0, 4, 16) to 28, layout(INT, FLOAT, IVEC3))
        assertEquals(listOf(0, 16) to 32, layout(FLOAT, VEC4))
    }

    @Test
    fun `sampler info`() {
        val buffer = UniformValue.samplerInfo(1920 to 1080, listOf(1920 to 1080, 256 to 256))
        assertEquals(24, buffer.limit())
        assertContentEquals(floatArrayOf(1920.0f, 1080.0f, 1920.0f, 1080.0f, 256.0f, 256.0f), FloatArray(6) { buffer.getFloat(it * 4) })
    }

    @Test
    fun `globals layout`() {
        val buffer = PostGlobals.pack(Vec3d(10.7, 64.2, -3.4), 0.75f, 0.5f, Vec2i(854, 480), 5, true)
        assertEquals(48, buffer.limit())
        assertEquals(listOf(10, 64, -4), List(3) { buffer.getInt(it * 4) })
        assertEquals(0.75f, buffer.getFloat(12))
        assertEquals(-0.7f, buffer.getFloat(16), 0.0001f)
        assertEquals(-0.2f, buffer.getFloat(20), 0.0001f)
        assertEquals(-0.6f, buffer.getFloat(24), 0.0001f)
        assertEquals(0.5f, buffer.getFloat(28))
        assertEquals(854.0f, buffer.getFloat(32))
        assertEquals(480.0f, buffer.getFloat(36))
        assertEquals(5, buffer.getInt(40))
        assertEquals(1, buffer.getInt(44))
    }

    @Test
    fun `game time`() {
        assertEquals(0.2500208f, PostGlobals.gameTime(30000, 0.5f), 0.0000001f)
        assertEquals(-0.0416458f, PostGlobals.gameTime(-1000, 0.5f), 0.0000001f)
    }

    @Test
    fun `globals without a world keep the last camera`() {
        val buffer = PostGlobals.pack(Vec3d(10.7, 64.2, -3.4), 0.75f, 0.0f, Vec2i(854, 480), 5, false)
        assertEquals(listOf(10, 64, -4), List(3) { buffer.getInt(it * 4) })
        assertEquals(-0.6f, buffer.getFloat(24), 0.0001f)
        assertEquals(0.0f, buffer.getFloat(28))
    }
}
