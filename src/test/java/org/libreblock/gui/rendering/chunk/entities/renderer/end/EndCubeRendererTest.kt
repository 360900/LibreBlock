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

package org.libreblock.gui.rendering.chunk.entities.renderer.end

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.collections.primitive.ints.HeapIntList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer

class EndCubeRendererTest {

    @Test
    fun `first portal layer`() {
        val uv = EndCubeRenderer.layerUV(1, 0.5f, 0.5f, 0.0f)
        assertEquals(10.02005f, uv.x, 1.0E-4f)
        assertEquals(2.97364f, uv.y, 1.0E-4f)
    }

    @Test
    fun layers() {
        assertEquals(15, EndCubeRenderer.PORTAL_LAYERS)
        assertEquals(16, EndCubeRenderer.GATEWAY_LAYERS)
        assertEquals(16, EndCubeRenderer.COLORS.size)
        assertEquals(0.022087f, EndCubeRenderer.COLORS[0].x)
        assertEquals(0.661491f, EndCubeRenderer.COLORS[15].z)
    }

    @Test
    fun `every cube face is front facing from outside`() {
        val flags = BooleanArray(2)
        EndCubeRenderer.index(object : QuadConsumer {
            override fun addIndexQuad(front: Boolean, reverse: Boolean) {
                flags[0] = front
                flags[1] = reverse
            }
        })
        for ((direction, positions) in BlockEntityRenderLogic.END_CUBE_FACES) {
            val indices = HeapIntList()
            IndexUtil.addTriangleQuad(indices, 0, flags[0], flags[1])
            assertEquals(6, indices.size, "$direction")
            for (triangle in 0 until 2) {
                val (a, b, c) = (0 until 3).map { indices[triangle * 3 + it] * 3 }
                val u = Vec3f(positions[b] - positions[a], positions[b + 1] - positions[a + 1], positions[b + 2] - positions[a + 2])
                val v = Vec3f(positions[c] - positions[a], positions[c + 1] - positions[a + 1], positions[c + 2] - positions[a + 2])
                val normal = Vec3f(u.y * v.z - u.z * v.y, u.z * v.x - u.x * v.z, u.x * v.y - u.y * v.x)
                assertTrue(normal.x * direction.vectorf.x + normal.y * direction.vectorf.y + normal.z * direction.vectorf.z > 0.0f, "$direction triangle $triangle")
            }
        }
    }

    /** The outline pass submits all six faces again, every vertex at UV 0,0. */
    @Test
    fun `outline variant covers the six faces at uv zero`() {
        val texture = object : ShaderTexture {
            override val shaderId = 1
            override val transparency = TextureTransparencies.OPAQUE
            override fun transformUV(uv: Vec2f) = uv
            override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
            override fun transformU(u: Float) = u
            override fun transformV(v: Float) = v
            override fun transformUV(uv: PackedUV) = uv
        }
        val faces = ArrayList<FloatArray>()
        EndCubeRenderer.outline(object : BlockVertexConsumer {
            override fun ensureSize(primitives: Int) = Unit
            override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
                for (vertex in 0 until 4) assertEquals(PackedUV(0.0f, 0.0f).raw, uv.raw[vertex])
                assertEquals(Vec3f.EMPTY, offset)
                faces += positions.copyOf()
            }
        }, texture)
        assertEquals(BlockEntityRenderLogic.END_CUBE_FACES.values.map { it.toList() }.toSet(), faces.map { it.toList() }.toSet())
        assertEquals(6, faces.size)
    }

    @Test
    fun `game time`() {
        assertEquals(5.5f / 24000.0f, WorldTime.shaderTime(24005L, 0.5f), 1.0E-9f)
        assertEquals(0.00022917f, WorldTime.shaderTime(24005L, 0.5f), 1.0E-8f)
    }
}
