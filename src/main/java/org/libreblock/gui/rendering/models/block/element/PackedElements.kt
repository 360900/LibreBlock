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

package org.libreblock.gui.rendering.models.block.element

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import java.util.EnumMap

/** The elements of a large model in a few arrays, about a fourth of the memory of [ModelElement]s; each access makes the element anew. */
class PackedElements private constructor(
    override val size: Int,
    /** The texture names of all faces, each once */
    val textures: List<String>,
    private val bounds: FloatArray,
    private val origins: FloatArray,
    private val matrices: Array<FloatArray>,
    private val matrix: IntArray,
    private val shades: ByteArray,
    private val lights: ByteArray,
    /** The first face of each element, and the end of the last one's */
    private val first: IntArray,
    private val sides: ByteArray,
    private val uv: FloatArray,
    private val tints: IntArray,
    private val names: IntArray,
) : AbstractList<ModelElement>(), RandomAccess {
    val bytes: Long get() = size * ELEMENT_BYTES + sides.size * FACE_BYTES

    private fun FloatArray.vec(index: Int) = Vec3f(this[index], this[index + 1], this[index + 2])

    override fun get(index: Int): ModelElement {
        if (index !in 0 until size) throw IndexOutOfBoundsException("Element $index of $size")
        val faces = EnumMap<Directions, ModelFace>(Directions::class.java)
        for (face in first[index] until first[index + 1]) {
            val side = sides[face].toInt()
            val rect = if (side and HAS_UV == 0) null else FaceUV(uv[face * 4], uv[face * 4 + 1], uv[face * 4 + 2], uv[face * 4 + 3])
            faces[Directions.VALUES[side and 7]] = ModelFace(textures[names[face] ushr 5], rect, names[face] and 3, tints[face], Directions.VALUES.getOrNull((names[face] ushr 2) and 7))
        }
        val rotation = if (matrix[index] == NONE) null else ElementRotation(origins.vec(index * 3), matrices[matrix[index]])
        return ModelElement(bounds.vec(index * 6), bounds.vec(index * 6 + 3), faces, rotation, Directions.VALUES.getOrNull(shades[index].toInt()), lights[index].toInt())
    }

    class Builder {
        private val textures = LinkedHashMap<String, Int>()
        private val matrices = LinkedHashMap<List<Float>, Int>()
        private val arrays = ArrayList<FloatArray>()
        private var bounds = FloatArray(0)
        private var origins = FloatArray(0)
        private var matrix = IntArray(0)
        private var shades = ByteArray(0)
        private var lights = ByteArray(0)
        private var first = IntArray(0)
        private var sides = ByteArray(0)
        private var uv = FloatArray(0)
        private var tints = IntArray(0)
        private var names = IntArray(0)
        private var size = 0
        private var faces = 0

        private fun elements(capacity: Int) {
            bounds = bounds.copyOf(capacity * 6)
            origins = origins.copyOf(capacity * 3)
            matrix = matrix.copyOf(capacity)
            shades = shades.copyOf(capacity)
            lights = lights.copyOf(capacity)
            first = first.copyOf(capacity + 1)
        }

        private fun faces(capacity: Int) {
            sides = sides.copyOf(capacity)
            uv = uv.copyOf(capacity * 4)
            tints = tints.copyOf(capacity)
            names = names.copyOf(capacity)
        }

        private fun FloatArray.put(index: Int, value: Vec3f) {
            this[index] = value.x
            this[index + 1] = value.y
            this[index + 2] = value.z
        }

        fun add(element: ModelElement) {
            if (size == matrix.size) elements(maxOf(LARGE * 2, size + size / 2))
            bounds.put(size * 6, element.from)
            bounds.put(size * 6 + 3, element.to)
            matrix[size] = NONE
            element.rotation?.let { rotation ->
                origins.put(size * 3, rotation.origin)
                matrix[size] = matrices.getOrPut(rotation.matrix.asList()) { arrays += rotation.matrix; arrays.size - 1 }
            }
            shades[size] = (element.shadeDirection?.ordinal ?: NONE).toByte()
            lights[size] = element.lightEmission.toByte()
            first[size] = faces
            for ((direction, face) in element.faces) add(direction, face)
            first[++size] = faces
        }

        private fun add(direction: Directions, face: ModelFace) {
            if (faces == sides.size) faces(maxOf(LARGE * 2 * Directions.SIZE, faces + faces / 2))
            sides[faces] = (direction.ordinal or if (face.uv == null) 0 else HAS_UV).toByte()
            face.uv?.let { rect ->
                uv[faces * 4] = rect.u1
                uv[faces * 4 + 1] = rect.v1
                uv[faces * 4 + 2] = rect.u2
                uv[faces * 4 + 3] = rect.v2
            }
            tints[faces] = face.tintIndex
            names[faces] = face.rotation or ((face.cull?.ordinal ?: Directions.SIZE) shl 2) or (textures.getOrPut(face.texture) { textures.size } shl 5)
            faces++
        }

        fun build(): PackedElements {
            elements(size)
            faces(faces)
            return PackedElements(size, textures.keys.toList(), bounds, origins, arrays.toTypedArray(), matrix, shades, lights, first, sides, uv, tints, names)
        }
    }

    companion object {
        /** The elements from which a model is large */
        const val LARGE = 64
        private const val NONE = -1
        private const val HAS_UV = 8
        private const val ELEMENT_BYTES = 46L
        private const val FACE_BYTES = 25L
    }
}
