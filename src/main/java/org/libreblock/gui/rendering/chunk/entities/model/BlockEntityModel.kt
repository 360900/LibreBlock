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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.model.code.PoseSnapshot
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import kotlin.math.cos
import kotlin.math.sin

/** One cube of a block entity model, in model pixels relative to its part origin. */
data class ModelCube(
    val texture: ResourceLocation,
    val textureSize: Vec2i,
    val textureOffset: Vec2i,
    val from: Vec3f,
    val size: Vec3f,
    val inflate: Float = 0.0f,
    val mirror: Boolean = false,
    val faces: Set<Directions> = Directions.VALUES.toSet(),
    /** Texture scale per axis: UVs are computed as if the texture were [textureSize] times this scale. */
    val uScale: Float = 1.0f,
    val vScale: Float = 1.0f,
    /** Inflation per axis, replacing [inflate] when set. */
    val inflateAxes: Vec3f? = null,
    /** The normal of every face, replacing the face direction when set. */
    val normal: Vec3f? = null,
) {
    fun quads(): List<ModelQuad> {
        val grow = inflateAxes ?: Vec3f(inflate)
        val min = MVec3f(from - grow)
        val max = MVec3f(from + size + grow)
        if (mirror) {
            val x = min.x
            min.x = max.x
            max.x = x
        }

        val width = size.x
        val height = size.y
        val depth = size.z
        val u0 = textureOffset.x.toFloat()
        val v0 = textureOffset.y.toFloat()
        val u1 = u0 + depth
        val u2 = u0 + depth + width
        val u22 = u0 + depth + 2 * width
        val u3 = u0 + depth + width + depth
        val u4 = u0 + depth + width + depth + width
        val v1 = v0 + depth
        val v2 = v0 + depth + height

        val quads = ArrayList<ModelQuad>(faces.size)
        for (direction in faces) {
            val (positions, uvs, area) = when (direction) {
                Directions.DOWN -> Quad(
                    floatArrayOf(max.x, min.y, max.z, min.x, min.y, max.z, min.x, min.y, min.z, max.x, min.y, min.z),
                    floatArrayOf(u2, v0, u1, v0, u1, v1, u2, v1),
                    width * depth,
                )

                Directions.UP -> Quad(
                    floatArrayOf(max.x, max.y, min.z, min.x, max.y, min.z, min.x, max.y, max.z, max.x, max.y, max.z),
                    floatArrayOf(u22, v1, u2, v1, u2, v0, u22, v0),
                    width * depth,
                )

                Directions.WEST -> Quad(
                    floatArrayOf(min.x, min.y, min.z, min.x, min.y, max.z, min.x, max.y, max.z, min.x, max.y, min.z),
                    floatArrayOf(u1, v1, u0, v1, u0, v2, u1, v2),
                    depth * height,
                )

                Directions.NORTH -> Quad(
                    floatArrayOf(max.x, min.y, min.z, min.x, min.y, min.z, min.x, max.y, min.z, max.x, max.y, min.z),
                    floatArrayOf(u2, v1, u1, v1, u1, v2, u2, v2),
                    width * height,
                )

                Directions.EAST -> Quad(
                    floatArrayOf(max.x, min.y, max.z, max.x, min.y, min.z, max.x, max.y, min.z, max.x, max.y, max.z),
                    floatArrayOf(u3, v1, u2, v1, u2, v2, u3, v2),
                    depth * height,
                )

                Directions.SOUTH -> Quad(
                    floatArrayOf(min.x, min.y, max.z, max.x, min.y, max.z, max.x, max.y, max.z, min.x, max.y, max.z),
                    floatArrayOf(u4, v1, u3, v1, u3, v2, u4, v2),
                    width * height,
                )
            }
            if (area <= 0.0f) continue

            val normal = MVec3f(this.normal ?: direction.vectorf)
            if (mirror) {
                swap(positions, uvs, 0, 3)
                swap(positions, uvs, 1, 2)
                normal.x = -normal.x
            }
            for (index in uvs.indices step 2) {
                uvs[index] /= textureSize.x * uScale
                uvs[index + 1] /= textureSize.y * vScale
            }
            quads += ModelQuad(direction, positions, uvs, normal.unsafe)
        }
        return quads
    }

    private data class Quad(val positions: FloatArray, val uvs: FloatArray, val area: Float)

    private fun swap(positions: FloatArray, uvs: FloatArray, first: Int, second: Int) {
        for (component in 0 until 3) {
            val a = first * 3 + component
            val b = second * 3 + component
            val value = positions[a]
            positions[a] = positions[b]
            positions[b] = value
        }
        for (component in 0 until 2) {
            val a = first * 2 + component
            val b = second * 2 + component
            val value = uvs[a]
            uvs[a] = uvs[b]
            uvs[b] = value
        }
    }
}

/** A face of a cube with four positions, four UVs and one normal. */
data class ModelQuad(
    val direction: Directions,
    /** Model pixels, relative to the part origin. */
    val positions: FloatArray,
    val uvs: FloatArray,
    val normal: Vec3f,
)

/** A placed model part. Rotation is X, then Y, then Z, in radians. */
data class ModelPart(
    val pivot: Vec3f = Vec3f.EMPTY,
    val rotation: Vec3f = Vec3f.EMPTY,
    val scale: Vec3f = Vec3f(1.0f),
    val cubes: List<ModelCube> = emptyList(),
    val children: Map<String, ModelPart> = emptyMap(),
)

/** A block entity model in block-local model pixels, before the renderer's outer transform. */
data class BlockEntityModel(val parts: Map<String, ModelPart>) {
    /** Every part with its dotted pose path and the index of its parent (-1 for a root), parents before their children. */
    val flat: List<FlatPart> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val flat = ArrayList<FlatPart>()
        fun add(name: String, path: String, parent: Int, part: ModelPart) {
            val index = flat.size
            flat += FlatPart(name, path, parent, part)
            for ((child, value) in part.children) add(child, (if (path.isEmpty()) child else "$path.$child").intern(), index, value)
        }
        for ((name, part) in parts) add(name, name.intern(), -1, part)
        flat
    }

    /** Kept by [org.libreblock.gui.rendering.entities.model.code.ModelPose] for all poses of this model. */
    @Volatile
    internal var poseLayout: PoseSnapshot.Layout? = null

    class FlatPart(val name: String, val path: String, val parent: Int, val part: ModelPart)

    fun evaluate(transform: ModelTransform = ModelTransform.IDENTITY): List<EvaluatedFace> {
        val faces = ArrayList<EvaluatedFace>()
        for ((name, part) in parts) {
            part.evaluate(name, MVec3f(), transform, faces)
        }
        return faces
    }

    private fun ModelPart.evaluate(path: String, parentPivot: MVec3f, transform: ModelTransform, output: MutableList<EvaluatedFace>) {
        val pivot = MVec3f(parentPivot + this.pivot / BLOCK_SIZE)
        for ((index, cube) in cubes.withIndex()) {
            for (quad in cube.quads()) {
                val vertices = ArrayList<EvaluatedVertex>(4)
                for (vertex in 0 until 4) {
                    var x = quad.positions[vertex * 3 + 0] / BLOCK_SIZE
                    var y = quad.positions[vertex * 3 + 1] / BLOCK_SIZE
                    var z = quad.positions[vertex * 3 + 2] / BLOCK_SIZE

                    x *= scale.x
                    y *= scale.y
                    z *= scale.z

                    val point = MVec3f(x, y, z)
                    point.rotateXYZ(rotation)
                    point += pivot
                    transform.apply(point)

                    vertices += EvaluatedVertex(point.unsafe, quad.uvs[vertex * 2], quad.uvs[vertex * 2 + 1])
                }
                output += EvaluatedFace(path, index, cube.texture, quad.direction, vertices)
            }
        }
        for ((name, child) in children) {
            child.evaluate("$path.$name", pivot, transform, output)
        }
    }
}

data class EvaluatedVertex(val position: Vec3f, val u: Float, val v: Float)
data class EvaluatedFace(
    val part: String,
    val cube: Int,
    val texture: ResourceLocation,
    val direction: Directions,
    val vertices: List<EvaluatedVertex>,
)

/** Translate, then rotate X, Y, Z, then scale a point. */
data class ModelTransform(
    val translation: Vec3f = Vec3f.EMPTY,
    val rotation: Vec3f = Vec3f.EMPTY,
    val scale: Vec3f = Vec3f(1.0f),
    val pivot: Vec3f = Vec3f.EMPTY,
) {
    fun apply(point: MVec3f) {
        point -= pivot
        point *= scale
        point.rotateXYZ(rotation)
        point += pivot
        point += translation
    }

    companion object {
        val IDENTITY = ModelTransform()
    }
}

/** Right-handed rotation applying X, then Y, then Z (the matrix Rz Ry Rx). */
fun MVec3f.rotateXYZ(rotation: Vec3f) {
    var cos = cos(rotation.x)
    var sin = sin(rotation.x)
    var a = y * cos - z * sin
    var b = y * sin + z * cos
    y = a; z = b
    cos = cos(rotation.y); sin = sin(rotation.y)
    a = x * cos + z * sin
    b = -x * sin + z * cos
    x = a; z = b
    cos = cos(rotation.z); sin = sin(rotation.z)
    a = x * cos - y * sin
    b = x * sin + y * cos
    x = a; y = b
}
