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
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.baked.SkeletalBakeContext
import org.libreblock.gui.rendering.skeletal.mesh.AbstractSkeletalMeshBuilder
import org.libreblock.gui.rendering.skeletal.model.textures.SkeletalTexture
import org.libreblock.gui.rendering.skeletal.model.textures.SkeletalTextureInstance
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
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

        override fun addQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String) {
            this.uv = uv.raw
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
}
