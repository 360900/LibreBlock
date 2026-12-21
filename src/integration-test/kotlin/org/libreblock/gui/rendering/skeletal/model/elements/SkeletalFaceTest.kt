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

package org.libreblock.gui.rendering.skeletal.model.elements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.baked.SkeletalBakeContext
import org.libreblock.gui.rendering.skeletal.mesh.AbstractSkeletalMeshBuilder
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMesh
import org.libreblock.gui.rendering.skeletal.model.textures.SkeletalTexture
import org.libreblock.gui.rendering.skeletal.model.textures.SkeletalTextureInstance
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["block_entity_rendering"])
class SkeletalFaceTest {

    /** A 64x32 texture stored in a 64x64 texture array layer. */
    private object HalfHeight : ShaderTexture {
        override val shaderId get() = 1
        override val transparency = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = Vec2f(uv.x, uv.y * 0.5f)
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v * 0.5f)
        override fun transformUV(uv: PackedUV) = PackedUV(uv.u, uv.v * 0.5f)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v * 0.5f
    }

    private class Capture : AbstractSkeletalMeshBuilder(throw IllegalStateException(), throw IllegalStateException(), 0) {
        var uv: FloatArray? = null
        var quads: MutableList<Pair<FloatArray, Vec3f>>? = null

        override fun addQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String) {
            this.uv = uv.raw
            (quads ?: ArrayList<Pair<FloatArray, Vec3f>>().also { quads = it }) += positions.copyOf() to normal
        }
    }

    fun `custom uvs are mapped into the texture layer`() {
        val name = minecraft("entity/skeleton/skeleton")
        val face = SkeletalFace(texture = name, customPositions = FloatArray(12), customUvs = floatArrayOf(0.125f, 0.25f, 0.125f, 0.5f, 0.25f, 0.5f, 0.25f, 0.25f))
        val capture = Capture::class.java.allocate()
        val context = SkeletalBakeContext(transform = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), textures = mapOf(name to SkeletalTextureInstance(SkeletalTexture(Vec2i(64, 32)), HalfHeight)), consumer = capture)

        face.bake(context, Directions.NORTH, SkeletalElement(Vec3f.EMPTY, Vec3f.EMPTY, faces = emptyMap()), 0, "head")

        assertEquals(capture.uv!!.toList(), listOf(0.125f, 0.125f, 0.125f, 0.25f, 0.25f, 0.25f, 0.25f, 0.125f))
    }

    private fun assertCounterClockwise(positions: FloatArray, normal: Vec3f, label: String) {
        val ax = positions[3] - positions[0]; val ay = positions[4] - positions[1]; val az = positions[5] - positions[2]
        val bx = positions[6] - positions[0]; val by = positions[7] - positions[1]; val bz = positions[8] - positions[2]
        val x = ay * bz - az * by; val y = az * bx - ax * bz; val z = ax * by - ay * bx
        assertTrue(x * normal.x + y * normal.y + z * normal.z > 0.0f, "$label: face is clockwise from outside")
    }

    fun `default cube faces are counter-clockwise from outside`() {
        val name = minecraft("entity/skeleton/skeleton")
        val capture = Capture::class.java.allocate()
        val context = SkeletalBakeContext(
            transform = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()),
            textures = mapOf(name to SkeletalTextureInstance(SkeletalTexture(Vec2i(64, 32)), HalfHeight)),
            consumer = capture,
        )
        val faces = Directions.VALUES.associateWith { SkeletalFace(uv = FaceUV(0.0f, 0.0f, 1.0f, 1.0f), texture = name) }
        val element = SkeletalElement(from = Vec3f(-8.0f), to = Vec3f(8.0f), uv = Vec2i(0, 0), faces = faces)

        element.bake(context, "cube")

        assertEquals(capture.quads!!.size, 6)
        for ((positions, normal) in capture.quads!!) assertCounterClockwise(positions, normal, normal.toString())
    }

    fun `skeletal mesh keeps counter-clockwise faces front-facing`() {
        val context = EntityRendererTestUtil.createContext()
        val mesh = SkeletalMesh(context)
        try {
            val positions = floatArrayOf(0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f)
            mesh.addQuad(positions, UnpackedUVArray(FloatArray(8)), 0, Vec3f(0.0f, 0.0f, 1.0f), HalfHeight, "test")
            assertEquals(mesh.index.toArray().toList(), listOf(0, 1, 2, 3))
        } finally {
            mesh.drop()
        }
    }
}
