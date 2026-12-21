/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.skeletal.baked.SkeletalBakeContext
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.rotateAssign

data class SkeletalFace(
    val uv: FaceUV? = null,
    val texture: ResourceLocation? = null,
    /** Model pixels, relative to the element origin; already inflated, mirrored and counter-clockwise from outside. */
    val customPositions: FloatArray? = null,
    /** Normalized texture coordinates in vertex order. */
    val customUvs: FloatArray? = null,
    val customNormal: Vec3f? = null,
) {


    fun bake(context: SkeletalBakeContext, direction: Directions, element: SkeletalElement, transform: Int, path: String) {
        val texture = context.textures[texture ?: context.texture ?: throw IllegalStateException("Element has no texture set!")] ?: throw IllegalStateException("Texture not found!")

        val positions: FaceVertexData
        val uvData: UnpackedUVArray

        if (customPositions != null) {
            positions = customPositions.copyOf()
            for (index in 0 until positions.size step 3) {
                positions[index] = positions[index] / BLOCK_SIZE + context.offset.x
                positions[index + 1] = positions[index + 1] / BLOCK_SIZE + context.offset.y
                positions[index + 2] = positions[index + 2] / BLOCK_SIZE + context.offset.z
            }
            val uvs = customUvs!!.copyOf()
            for (index in uvs.indices step 2) {
                uvs[index] = texture.texture.transformU(uvs[index])
                uvs[index + 1] = texture.texture.transformV(uvs[index + 1])
            }
            uvData = UnpackedUVArray(uvs)
            context.consumer.addQuad(positions, uvData, transform, customNormal ?: direction.vectorf, texture.texture, path)
            return
        }

        val from = context.offset + (element.from - context.inflate) / BLOCK_SIZE
        val to = context.offset + (element.to + context.inflate) / BLOCK_SIZE
        positions = reversed(CuboidUtil.positions(direction, from, to), Vec3f.LENGTH)

        val uv = this.uv ?: CuboidUtil.cubeUV(element.uv!!, element.from, element.to, direction)

        uvData = UnpackedUVArray(reversed(FaceUV(
            texture.texture.transformUV(Vec2f(uv.start.x, uv.end.y) / texture.properties.resolution),
            texture.texture.transformUV(Vec2f(uv.end.x, uv.start.y) / texture.properties.resolution),
        ).toArray(direction, 0).raw, Vec2f.LENGTH))

        val normal = MVec3f(direction.vectorf)

        if (context.rotation != null) {
            val origin = context.rotation.origin?.div(BLOCK_SIZE) ?: ((to + from) / 2.0f)

            val rad = -context.rotation.value.rad

            normal.rotateAssign(rad)
            normal.normalizeAssign()

            val vec = MVec3f()

            for (i in 0 until 4) {
                vec.read(positions, i * Vec3f.LENGTH)
                vec.rotateAssign(rad, origin, false)
                vec.write(positions, i * Vec3f.LENGTH)
            }
        }


        context.consumer.addQuad(positions, uvData, transform, normal.unsafe, texture.texture, path)
    }

    companion object {
        val DEFAULT = SkeletalFace()

        /** The four vertices of [size] components each in the opposite winding, keeping the first. */
        private fun reversed(vertices: FloatArray, size: Int) = FloatArray(vertices.size) { vertices[(4 - it / size) % 4 * size + it % size] }
    }
}
