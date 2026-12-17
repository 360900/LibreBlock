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

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.breaking.mesh.BreakingMeshBuilder
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Classic crumbling sorts quads on upload; improved transparency keeps emission order. */
@Test(groups = ["rendering"])
class BreakingMeshOrderTest {
    private object Texture : ShaderTexture {
        override val shaderId: Int = 1
        override val transparency: TextureTransparencies = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    private fun build(sorted: Boolean): FloatArray {
        val context = EntityRendererTestUtil.createContext()
        val builder = BreakingMeshBuilder(context, sorted)
        val uv = PackedUVArray(FloatArray(4) { PackedUV.pack(0.0f, 0.0f) })
        for (centre in listOf(1.0f, 4.0f, 2.0f)) {
            val positions = floatArrayOf(centre - 0.5f, 0.0f, 0.0f, centre + 0.5f, 0.0f, 0.0f, centre + 0.5f, 1.0f, 0.0f, centre - 0.5f, 1.0f, 0.0f)
            builder.addQuad(Vec3f.EMPTY, positions, uv, Texture, 0xFF, RGBColor(255), AmbientOcclusionUtil.EMPTY)
        }
        val mesh = builder.bake()
        return (mesh.buffer as DummyVertexBuffer).data
    }

    fun `classic crumbling sorts farthest centre first`() {
        val data = build(true)
        val stride = BreakingMeshBuilder.Struct.floats
        assertEquals(3.5f, data[0], 1.0E-5f)
        assertEquals(1.5f, data[4 * stride], 1.0E-5f)
        assertEquals(0.5f, data[8 * stride], 1.0E-5f)
    }

    fun `improved transparency keeps emission order`() {
        val data = build(false)
        val stride = BreakingMeshBuilder.Struct.floats
        assertEquals(0.5f, data[0], 1.0E-5f)
        assertEquals(3.5f, data[4 * stride], 1.0E-5f)
        assertEquals(1.5f, data[8 * stride], 1.0E-5f)
    }

    fun `decal uvs ignore the random block offset`() {
        val context = EntityRendererTestUtil.createContext()
        val builder = BreakingMeshBuilder(context)
        val positions = CuboidUtil.positions(Directions.UP, Vec3f.EMPTY, Vec3f.ONE)
        val offset = Vec3f(0.25f, -0.5f, 0.75f)
        val uv = PackedUVArray(FloatArray(4) { PackedUV.pack(0.0f, 0.0f) })
        builder.addQuad(offset, positions, uv, Texture, 0xFF, RGBColor(255), AmbientOcclusionUtil.EMPTY)
        val data = (builder.bake().buffer as DummyVertexBuffer).data
        val stride = BreakingMeshBuilder.Struct.floats
        for (vertex in 0 until 4) {
            val index = vertex * stride
            assertEquals(offset.x + positions[vertex * 3], data[index], 1.0E-5f)
            assertEquals(offset.y + positions[vertex * 3 + 1], data[index + 1], 1.0E-5f)
            assertEquals(offset.z + positions[vertex * 3 + 2], data[index + 2], 1.0E-5f)
            val expected = BreakingOverlayLogic.uv(Directions.UP, positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
            assertEquals(expected.first, data[index + 4], 1.0E-5f)
            assertEquals(expected.second, data[index + 5], 1.0E-5f)
        }
    }
}
