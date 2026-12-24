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

package org.libreblock.gui.rendering.models.block.element

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.FloatUtil.toFloat
import org.libreblock.data.Axes
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.toVec3f
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class ElementRotation(
    val origin: Vec3f,
    val matrix: FloatArray,
) {

    constructor(origin: Vec3f = ORIGIN, axis: Axes, angle: Float, rescale: Boolean = false) : this(origin, matrix(rotation(axis, angle), rescale))

    fun apply(positions: FaceVertexData) {
        for (index in 0 until VERTEX_DATA_COMPONENTS) {
            val offset = index * 3
            val x = positions[offset + 0] - origin.x
            val y = positions[offset + 1] - origin.y
            val z = positions[offset + 2] - origin.z
            positions[offset + 0] = matrix[0] * x + matrix[1] * y + matrix[2] * z + origin.x
            positions[offset + 1] = matrix[3] * x + matrix[4] * y + matrix[5] * z + origin.y
            positions[offset + 2] = matrix[6] * x + matrix[7] * y + matrix[8] * z + origin.z
        }
    }

    companion object {
        private val ORIGIN = Vec3f(0.5f)
        private const val RADIANS = (Math.PI / 180.0).toFloat()
        private val IDENTITY = floatArrayOf(1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f)

        fun rotation(axis: Axes, degrees: Float): FloatArray {
            if (degrees == 0.0f) return IDENTITY
            val radians = (degrees * RADIANS).toDouble()
            val c = cos(radians).toFloat()
            val s = sin(radians).toFloat()
            return when (axis) {
                Axes.X -> floatArrayOf(1.0f, 0.0f, 0.0f, 0.0f, c, -s, 0.0f, s, c)
                Axes.Y -> floatArrayOf(c, 0.0f, s, 0.0f, 1.0f, 0.0f, -s, 0.0f, c)
                Axes.Z -> floatArrayOf(c, -s, 0.0f, s, c, 0.0f, 0.0f, 0.0f, 1.0f)
            }
        }

        fun multiply(a: FloatArray, b: FloatArray) = FloatArray(9) { a[it / 3 * 3] * b[it % 3] + a[it / 3 * 3 + 1] * b[3 + it % 3] + a[it / 3 * 3 + 2] * b[6 + it % 3] }

        fun matrix(rotation: FloatArray, rescale: Boolean): FloatArray {
            if (!rescale || rotation.contentEquals(IDENTITY)) return rotation
            val scaled = rotation.copyOf()
            for (column in 0 until 3) {
                val scale = 1.0f / maxOf(abs(rotation[column]), abs(rotation[3 + column]), abs(rotation[6 + column]))
                for (row in 0 until 3) scaled[row * 3 + column] *= scale
            }
            return scaled
        }

        fun deserialize(data: JsonObject): ElementRotation? {
            val rescale = data["rescale"]?.toBoolean() ?: false
            val origin = data["origin"]?.toVec3f()?.let { it / BLOCK_SIZE } ?: ORIGIN

            val rotation = data["axis"]?.let { rotation(Axes[it.toString()], data["angle"]?.toFloat() ?: 0.0f) }
                ?: multiply(rotation(Axes.Z, data["z"]?.toFloat() ?: 0.0f), multiply(rotation(Axes.Y, data["y"]?.toFloat() ?: 0.0f), rotation(Axes.X, data["x"]?.toFloat() ?: 0.0f)))
            if (rotation.contentEquals(IDENTITY)) return null

            return ElementRotation(origin, matrix(rotation, rescale))
        }
    }
}
