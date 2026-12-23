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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.sqrt

/** Emits code-built models as block quads in block space, for item forms and block-state forms. */
object CodeModelEmitter {

    /** A transformed quad: block-space positions, model UVs (0 to 1) and its complete texture file. The quads of one cube follow each other and share its number [cube]. */
    class EmittedQuad(val part: String, val texture: ResourceLocation, val direction: Directions, val positions: FloatArray, val uvs: FloatArray, val cube: Int = -1)

    /**
     * The quads of [model] under [matrix]. [texture] replaces every cube texture with a complete texture file.
     * Positions are model pixels divided by 16; parts use the X, then Y, then Z rotation order.
     */
    fun quads(model: BlockEntityModel, matrix: Mat4f, poses: PoseMap = emptyMap(), texture: ResourceLocation? = null): List<EmittedQuad> {
        val quads = ArrayList<EmittedQuad>()
        for ((name, part) in model.parts) {
            quads(part, name, matrix, poses, texture, quads)
        }
        return quads
    }

    private fun quads(part: ModelPart, path: String, parent: Mat4f, poses: PoseMap, override: ResourceLocation?, output: MutableList<EmittedQuad>) {
        val matrix = partMatrix(parent, part, poses[path])
        for (cube in part.cubes) {
            val texture = override ?: cube.texture.texture()
            val number = output.size
            for (quad in cube.quads()) {
                val positions = FloatArray(12)
                for (vertex in 0 until 4) {
                    val point = transform(matrix, quad.positions[vertex * 3] / BLOCK_SIZE, quad.positions[vertex * 3 + 1] / BLOCK_SIZE, quad.positions[vertex * 3 + 2] / BLOCK_SIZE)
                    positions[vertex * 3] = point.x
                    positions[vertex * 3 + 1] = point.y
                    positions[vertex * 3 + 2] = point.z
                }
                output += EmittedQuad(path, texture, quad.direction, positions, quad.uvs, number)
            }
        }
        for ((name, child) in part.children) {
            quads(child, "$path.$name", matrix, poses, override, output)
        }
    }

    fun emit(textures: StaticTextureArray, model: BlockEntityModel, matrix: Mat4f, consumer: BlockVertexConsumer, tint: RGBColor = WHITE, poses: PoseMap = emptyMap(), texture: ResourceLocation? = null, shade: Boolean = true, surface: TextureSurface = TextureSurface.DEFAULT) {
        for (quad in quads(model, matrix, poses, texture)) {
            val shaderTexture = textures[quad.texture] ?: continue
            if (shaderTexture.state != TextureStates.LOADED) continue
            emit(quad, surface.texture(shaderTexture), consumer, tint, shade)
        }
    }

    /** Emits every quad of [model] sampling [texture], a texture outside the static atlas such as a loaded skin. */
    fun emit(model: BlockEntityModel, matrix: Mat4f, consumer: BlockVertexConsumer, texture: ShaderTexture, tint: RGBColor = WHITE, poses: PoseMap = emptyMap(), shade: Boolean = true, surface: TextureSurface = TextureSurface.DEFAULT) {
        for (quad in quads(model, matrix, poses)) emit(quad, surface.texture(texture), consumer, tint, shade)
    }

    private fun emit(quad: EmittedQuad, shaderTexture: ShaderTexture, consumer: BlockVertexConsumer, tint: RGBColor, shade: Boolean) {
        val uv = PackedUVArray()
        for (vertex in 0 until 4) {
            uv[vertex] = shaderTexture.transformUV(quad.uvs[vertex * 2], quad.uvs[vertex * 2 + 1])
        }
        consumer.addQuad(Vec3f.EMPTY, quad.positions, uv, shaderTexture, LightLevel.MAX_LEVEL, if (shade) shade(tint, normal(quad.positions)) else tint, AmbientOcclusionUtil.EMPTY)
    }

    fun partMatrix(parent: Mat4f, part: ModelPart, pose: CodeModelRenderer.PartPose?): Mat4f {
        val matrix = MMat4f().apply { this *= parent }
        pose?.translation?.let { matrix.translateAssign(it / BLOCK_SIZE) }
        matrix.translateAssign(part.pivot / BLOCK_SIZE)
        val rotation = pose?.rotation ?: part.rotation
        matrix.rotateZAssign(rotation.z)
        matrix.rotateYAssign(rotation.y)
        matrix.rotateXAssign(rotation.x)
        matrix.scaleAssign(pose?.scale ?: part.scale)
        return matrix.unsafe
    }

    fun transform(matrix: Mat4f, x: Float, y: Float, z: Float) = Vec3f(
        matrix[0, 0] * x + matrix[0, 1] * y + matrix[0, 2] * z + matrix[0, 3],
        matrix[1, 0] * x + matrix[1, 1] * y + matrix[1, 2] * z + matrix[1, 3],
        matrix[2, 0] * x + matrix[2, 1] * y + matrix[2, 2] * z + matrix[2, 3],
    )

    private fun normal(positions: FloatArray): Vec3f {
        val ax = positions[3] - positions[0]; val ay = positions[4] - positions[1]; val az = positions[5] - positions[2]
        val bx = positions[6] - positions[0]; val by = positions[7] - positions[1]; val bz = positions[8] - positions[2]
        val x = ay * bz - az * by
        val y = az * bx - ax * bz
        val z = ax * by - ay * bx
        val length = sqrt(x * x + y * y + z * z)
        if (length == 0.0f) return Vec3f(0.0f, 1.0f, 0.0f)
        return Vec3f(x / length, y / length, z / length)
    }

    /** Directional diffuse shade of a face normal, matching the block face shades on the axes. */
    fun shade(normal: Vec3f): Float = normal.x * normal.x * 0.6f + normal.z * normal.z * 0.8f + normal.y * normal.y * if (normal.y > 0.0f) 1.0f else 0.5f

    private fun shade(tint: RGBColor, normal: Vec3f): RGBColor {
        val shade = shade(normal)
        return RGBColor((tint.red * shade).toInt(), (tint.green * shade).toInt(), (tint.blue * shade).toInt())
    }

    val WHITE = RGBColor(255, 255, 255)
}
