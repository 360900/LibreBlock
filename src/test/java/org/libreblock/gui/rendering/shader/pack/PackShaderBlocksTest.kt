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

package org.libreblock.gui.rendering.shader.pack

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.camera.fog.FogState
import kotlin.test.assertEquals

class PackShaderBlocksTest {

    @Test
    fun `block sizes`() {
        assertEquals(listOf(48, 64, 160, 48, 32, 80, 32, 48, 16, 96, 144), PackBlock.entries.map { it.size })
    }

    @Test
    fun `matrices are written column by column`() {
        val matrix = Mat4f().translate(3.0f, 4.0f, 5.0f)
        val data = PackShaderBlocks.transforms(matrix)
        assertEquals(listOf(3.0f, 4.0f, 5.0f, 1.0f), (12 until 16).map { data.getFloat(it * 4) })
        assertEquals(listOf(1.0f, 0.0f, 0.0f, 0.0f), (16 until 20).map { data.getFloat(it * 4) })
        assertEquals(listOf(1.0f, 1.0f, 1.0f, 1.0f), (32 until 36).map { data.getFloat(it * 4) })
        assertEquals(listOf(0.0f, 0.0f, 0.0f), (36 until 39).map { data.getFloat(it * 4) })
    }

    @Test
    fun `fog members`() {
        val fog = FogState().apply { start = 1.0f; end = 2.0f; renderStart = 3.0f; renderEnd = 4.0f; skyEnd = 5.0f; cloudEnd = 6.0f }
        val data = PackShaderBlocks.fog(fog)
        assertEquals(1.0f, data.getFloat(12))
        assertEquals(listOf(1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f), (4 until 10).map { data.getFloat(it * 4) })
        fog.enabled = false
        val disabled = PackShaderBlocks.fog(fog)
        assertEquals(listOf(0.0f, 0.0f, 0.0f, 0.0f), (0 until 4).map { disabled.getFloat(it * 4) })
        assertEquals(List(6) { Float.MAX_VALUE }, (4 until 10).map { disabled.getFloat(it * 4) })
    }

    @Test
    fun `the interface goes from the top left corner down with the far plane at depth zero`() {
        val view = Mat4f().translate(0.0f, 0.0f, PackShaderBlocks.INTERFACE_DEPTH)
        for ((zeroToOne, far) in listOf(true to 0.0f, false to -1.0f)) {
            val matrix = PackShaderBlocks.ortho(Vec2f(320.0f, 240.0f), zeroToOne) * view
            fun check(position: Vec4f, x: Float, y: Float, z: Float) {
                val clip = matrix * position
                for ((actual, expected) in listOf(clip.x to x, clip.y to y, clip.z to z, clip.w to 1.0f)) assertEquals(expected, actual, 0.0001f)
            }
            check(Vec4f(0.0f, 0.0f, 0.0f, 1.0f), -1.0f, 1.0f, far)
            check(Vec4f(320.0f, 240.0f, 0.0f, 1.0f), 1.0f, -1.0f, far)
            check(Vec4f(160.0f, 120.0f, 10000.0f, 1.0f), 0.0f, 0.0f, 1.0f)
        }
    }

    @Test
    fun `light as bytes, also before there is any`() {
        assertEquals(listOf(0, 0, 128, 255, 255, 0), listOf(-1.0f, 0.0f, 0.5f, 1.0f, 3.0f, Float.NaN).map { PackFrame.channel(it).toInt() and 0xFF })
    }
}
