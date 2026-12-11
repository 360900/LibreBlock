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

package org.libreblock.gui.rendering.models.baked

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshBuilder
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.Shades
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["models"])
class BakedFaceTest {
    private val texture = "block/test"

    private fun texture(): Texture {
        val manager = BakedModelTestUtil.createTextureManager(texture)
        return manager.static.create(texture.toResourceLocation()).apply { this::loader.forceSet(DummyTextureLoader); load(RenderContext::class.java.allocate()); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE }
    }

    private fun singleMesh(): ChunkMeshBuilder {
        val mesh = ChunkMeshBuilder::class.java.allocate()

        mesh::primitive.forceSet(PrimitiveTypes.QUAD)
        mesh::struct.forceSet(ChunkMeshBuilder.ChunkMeshStruct)

        mesh::class.java.getFieldOrNull("_data")!!.forceSet(mesh, HeapFloatList(1000))

        mesh::estimate.forceSet(1000)

        return mesh
    }

    private fun mesh(): ChunkMeshesBuilder {
        val mesh = ChunkMeshesBuilder::class.java.allocate()
        mesh::opaque.forceSet(singleMesh())

        return mesh
    }

    fun mixed() {
        // TODO: negative uv is not supported anymore
        val face = BakedFace(floatArrayOf(0f, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f), UnpackedUVArray(floatArrayOf(-1f, -2f, -3f, -4f, -5f, -6f, -7f, -8f)), Shades.UP, -1, null, texture())

        val mesh = mesh()

        face.render(Vec3f(0.0f, 0.0f, 0.0f), mesh, null, byteArrayOf(0, 0, 0, 0, 0, 0, 0), AmbientOcclusionUtil.EMPTY)

        val texture = 0.buffer()
        val lightTint = 0xFFFFFF.buffer()

        val data = mesh.opaque.data.toArray()
        val expected = floatArrayOf(
            0f, 1f, 2f, PackedUV(-1f, -2f).raw, texture, lightTint,
            3f, 4f, 5f, PackedUV(-3f, -4f).raw, texture, lightTint,
            6f, 7f, 8f, PackedUV(-5f, -6f).raw, texture, lightTint,
            9f, 10f, 11f, PackedUV(-7f, -8f).raw, texture, lightTint,
        )


        assertEquals(data, expected)
    }

    fun blockSouth() {
        val face = BakedFace(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)), Shades.UP, -1, null, texture())

        val mesh = mesh()

        face.render(Vec3f(0.0f, 0.0f, 0.0f), mesh, null, byteArrayOf(0, 0, 0, 0, 0, 0, 0), AmbientOcclusionUtil.EMPTY)

        val texture = 0.buffer()
        val lightTint = 0xFFFFFF.buffer()

        val data = mesh.opaque.data.toArray()
        val expected = floatArrayOf(
            0f, 0f, 0f, PackedUV(0f, 0f).raw, texture, lightTint,
            0f, 1f, 0f, PackedUV(0f, 1f).raw, texture, lightTint,
            0f, 1f, 1f, PackedUV(1f, 1f).raw, texture, lightTint,
            0f, 0f, 1f, PackedUV(1f, 0f).raw, texture, lightTint,
        )


        assertEquals(data, expected)
    }

    fun tintIndex() {
        val tints = RGBArray(2) { if (it == 0) 0x112233.rgb() else 0x445566.rgb() }
        for ((index, expected) in mapOf(-1 to 0xFFFFFF, 0 to 0x112233, 1 to 0x445566, 2 to 0xFFFFFF)) {
            val face = BakedFace(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)), Shades.UP, index, null, texture())
            val mesh = mesh()
            face.render(Vec3f(0.0f, 0.0f, 0.0f), mesh, tints, byteArrayOf(0, 0, 0, 0, 0, 0, 0), AmbientOcclusionUtil.EMPTY)
            assertEquals(mesh.opaque.data.toArray()[5], expected.buffer())
        }
    }

    // TODO: triangle order
}
