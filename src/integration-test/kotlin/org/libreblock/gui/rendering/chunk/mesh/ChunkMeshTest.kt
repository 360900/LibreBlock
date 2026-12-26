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

package org.libreblock.gui.rendering.chunk.mesh

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** rendering/terrain rule 78: translucent sorting reorders the face records, the baked-quad table stays */
@Test(groups = ["chunk_renderer"])
class ChunkMeshTest {

    private fun mesh(): Pair<ChunkMesh, DummyTexelBuffer> {
        val records = IntArray(2 * TerrainPacking.FACE_INTS).also { it[5] = 0; it[TerrainPacking.FACE_INTS + 5] = 1 }
        val buffer = DummyTexelBuffer(IntArray((2 * TerrainPacking.FACE_TEXELS + TerrainPacking.QUAD_TEXELS) * 4) { if (it < records.size) records[it] else -1 })
        val mesh = ChunkMesh(buffer, SectionPosition(0, 0, 0), 2, records, floatArrayOf(3.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f))
        return Pair(mesh, buffer)
    }

    private fun ChunkMesh.resort(x: Float, y: Float, z: Float) = upload(sort(x, y, z)!!)

    /** the quad index of the face record at [face] */
    private fun DummyTexelBuffer.quad(face: Int) = texel(face * TerrainPacking.FACE_TEXELS + 1)[1]

    fun `farthest face first`() {
        val (mesh, buffer) = mesh()
        mesh.load()
        mesh.resort(0.0f, 0.0f, 0.0f)
        assertEquals(listOf(buffer.quad(0), buffer.quad(1)), listOf(1, 0))

        mesh.resort(10.0f, 0.0f, 0.0f)
        assertEquals(listOf(buffer.quad(0), buffer.quad(1)), listOf(0, 1))
        assertEquals(buffer.texel(4).toList(), listOf(-1, -1, -1, -1))
    }

    fun `only loaded meshes are resorted`() {
        val (mesh, buffer) = mesh()
        mesh.resort(0.0f, 0.0f, 0.0f)
        assertEquals(listOf(buffer.quad(0), buffer.quad(1)), listOf(0, 1))
    }

    fun `draws its faces from its texel buffer`() {
        val system = DummyRenderSystem(RenderContext::class.java.allocate())
        val (mesh, buffer) = mesh()
        mesh.load()
        mesh.draw(system)
        assertEquals(system.drawnQuads, 2L)
        assertEquals(buffer.unit, system.textureUnits.texelBuffer)
        assertEquals(mesh.quads, 4)
    }

    fun `only a layer with all faces in the same array gets a texture unit`() {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        for (sorted in listOf(false, true)) {
            fun bake(vararg units: Int): ChunkMesh? {
                val builder = TerrainMeshBuilder(context, SectionPosition(0, 0, 0), sorted)
                for ((layer, unit) in units.withIndex()) {
                    val flags = if (layer == 0) 0 else ShaderTextureIds.CLAMP
                    val texture = ShaderTextureIds.of(unit, layer, flags)
                    builder.add(Vec3f.EMPTY, FloatArray(12), PackedUVArray(), texture, IntArray(4), -1, IntArray(4))
                }
                return builder.bake()
            }
            assertEquals(bake()?.textureUnit, null)
            for ((units, expected) in listOf(intArrayOf(0, 0) to 0, intArrayOf(5, 5) to 5, intArrayOf(5, 7, 5) to -1)) {
                val mesh = bake(*units)!!
                try {
                    assertEquals(mesh.textureUnit, expected)
                } finally {
                    mesh.drop()
                }
            }
        }
    }
}
