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
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.TerrainMeshBuilder
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.Shades
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Face records and baked-quad table entries of rendering/shaders-core (Packed texel buffer layouts) */
@Test(groups = ["models"])
class BakedFaceTest {
    private val texture = "block/test"

    private fun texture(): Texture {
        val manager = BakedModelTestUtil.createTextureManager(texture)
        return manager.static.create(texture.toResourceLocation()).apply { this::loader.forceSet(DummyTextureLoader); load(RenderContext::class.java.allocate()); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE }
    }

    private fun mesh(): ChunkMeshesBuilder {
        val mesh = ChunkMeshesBuilder::class.java.allocate()
        mesh::opaque.forceSet(TerrainMeshBuilder(RenderContext::class.java.allocate(), SectionPosition(0, 0, 0)))

        return mesh
    }

    private fun south() = BakedFace(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)), Shades.UP, -1, null, texture())

    private fun corner(x: Float, y: Float, z: Float, u: Float, v: Float, texture: Int = 0) = intArrayOf(x.toRawBits(), y.toRawBits(), z.toRawBits(), u.toRawBits(), v.toRawBits(), texture, 0, 0)

    fun blockSouth() {
        val mesh = mesh()
        south().render(Vec3f(0.0f, 0.0f, 0.0f), mesh, null, byteArrayOf(0, 0, 0, 0, 0, 0, 0), AmbientOcclusionUtil.EMPTY)

        assertEquals(mesh.opaque.size, 1)
        assertEquals(mesh.opaque.face(0), intArrayOf(0x070707, 0xFFFFFF00.toInt(), -1, 0, 0, 0, 0, 0))
        // emission order is corner 0, 3, 2, 1 of the quad's own winding
        assertEquals(mesh.opaque.quad(0), corner(0f, 0f, 0f, 0f, 0f) + corner(0f, 0f, 1f, 1f, 0f) + corner(0f, 1f, 1f, 1f, 1f) + corner(0f, 1f, 0f, 0f, 1f))
    }

    fun tintIndex() {
        val tints = RGBArray(2) { if (it == 0) 0x112233.rgb() else 0x445566.rgb() }
        for ((index, expected) in mapOf(-1 to 0xFFFFFF, 0 to 0x112233, 1 to 0x445566, 2 to 0xFFFFFF)) {
            val face = BakedFace(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)), Shades.UP, index, null, texture())
            val mesh = mesh()
            face.render(Vec3f(0.0f, 0.0f, 0.0f), mesh, tints, byteArrayOf(0, 0, 0, 0, 0, 0, 0), AmbientOcclusionUtil.EMPTY)
            assertEquals(mesh.opaque.face(0)[1], TerrainPacking.color(expected))
        }
    }

    fun `block position and random offset in 1 15 block steps`() {
        val mesh = mesh()
        south().render(Vec3f(3.0f, 5.0f + 2.0f / 15.0f, 15.0f), mesh, null, null, null)
        assertEquals(mesh.opaque.face(0)[0], (232 shl 16) or (84 shl 8) or 52)
        assertEquals(mesh.opaque.quad(0).copyOfRange(0, 3), intArrayOf(0f.toRawBits(), 0f.toRawBits(), 0f.toRawBits()))
    }

    fun `identical baked quads are stored once`() {
        val mesh = mesh()
        val face = south()
        face.render(Vec3f(1.0f, 0.0f, 0.0f), mesh, null, null, null)
        face.render(Vec3f(2.0f, 7.0f, 9.0f), mesh, null, null, null)
        face.render(Vec3f(2.0f, 7.0f, 9.0f), mesh, RGBArray(1) { 0x123456.rgb() }, null, null)
        BakedFace(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 0.5f, 1f, 0.5f, 1f, 0f)), Shades.UP, -1, null, texture()).render(Vec3f.EMPTY, mesh, null, null, null)

        assertEquals(mesh.opaque.size, 4)
        assertEquals(mesh.opaque.unique, 2)
        assertEquals((0 until 4).map { mesh.opaque.face(it)[5] }, listOf(0, 0, 0, 1))
    }

    fun `a builder with arrays of earlier builds stores the same records`() {
        val texture = texture()
        fun build(quads: Int): List<List<Int>> {
            val mesh = mesh()
            for (index in 0 until quads) {
                val v = (index % 97) / 97.0f
                BakedFace(floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, v, 1f, v, 1f, 0f)), Shades.UP, -1, null, texture)
                    .render(Vec3f((index % 16).toFloat(), (index / 16 % 16).toFloat(), (index / 256 % 16).toFloat()), mesh, null, null, null)
            }
            val builder = mesh.opaque
            val records = (0 until builder.size).map { builder.face(it).toList() } + (0 until builder.unique).map { builder.quad(it).toList() }
            builder.drop()
            return records
        }
        val fresh = java.util.concurrent.CompletableFuture.supplyAsync { build(300) }.get()
        build(5000)
        assertEquals(build(300), fresh)
        assertEquals(build(300), fresh)
    }

    fun `light and brightness of each corner`() {
        val mesh = mesh()
        val face = south()
        // emission order: corners 0, 3, 2, 1
        val light = intArrayOf(0x00F00010, 0x00E00020, 0x00D00030, 0x00C00040)
        val brightness = intArrayOf(10, 20, 30, 40)
        mesh.addQuad(Vec3f.EMPTY, face.positions, face.packedUV, face.texture, TextureTransparencies.OPAQUE, light, 0xFFFFFF, brightness)

        val record = mesh.opaque.face(0)
        assertEquals(record[2], 10 or (40 shl 8) or (30 shl 16) or (20 shl 24))
        assertEquals(record[3], 0xF010 or (0xC040 shl 16))
        assertEquals(record[4], 0xD030 or (0xE020 shl 16))
    }
}
