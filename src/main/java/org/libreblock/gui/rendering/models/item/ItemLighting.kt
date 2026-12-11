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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.models.raw.light.GUILights
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Rules 30 and 31: diffuse brightness of item quads and light emission. */
object ItemLighting {
    const val GUI_LIGHT = 15728880

    val FLAT: Array<Vec3f>
    val BLOCK: Array<Vec3f>

    init {
        val lights = arrayOf(doubleArrayOf(0.2, 1.0, -0.7), doubleArrayOf(-0.2, 1.0, 0.7)).map { rotateY(rotateX(normalize(it), 3.0 * PI / 4.0), -PI / 8.0) }
        FLAT = lights.map { Vec3f(it[0].toFloat(), -it[1].toFloat(), it[2].toFloat()) }.toTypedArray()
        BLOCK = lights.map { rotateY(rotateX(it, 3.2375858), 1.0821041) }.map { Vec3f(it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) }.toTypedArray()
    }

    fun lights(light: GUILights) = if (light == GUILights.FRONT) FLAT else BLOCK

    fun diffuse(normal: Vec3f, lights: Array<Vec3f>): Float {
        val first = max(0.0f, lights[0].x * normal.x + lights[0].y * normal.y + lights[0].z * normal.z)
        val second = max(0.0f, lights[1].x * normal.x + lights[1].y * normal.y + lights[1].z * normal.z)
        return min(1.0f, 0.6f * (first + second) + 0.4f)
    }

    /** Raises the block and sky light of [packed] to at least [emission]. */
    fun emit(packed: Int, emission: Int): Int {
        if (emission == 0) return packed
        val block = max((packed shr 4) and 0xF, emission)
        val sky = max((packed shr 20) and 0xF, emission)
        return (packed and 0xFF0F_FF0F.toInt()) or (block shl 4) or (sky shl 20)
    }

    private fun normalize(vector: DoubleArray): DoubleArray {
        val length = sqrt(vector.sumOf { it * it })
        return DoubleArray(3) { vector[it] / length }
    }

    private fun rotateX(vector: DoubleArray, angle: Double) = doubleArrayOf(vector[0], vector[1] * cos(angle) - vector[2] * sin(angle), vector[1] * sin(angle) + vector[2] * cos(angle))

    private fun rotateY(vector: DoubleArray, angle: Double) = doubleArrayOf(vector[0] * cos(angle) + vector[2] * sin(angle), vector[1], -vector[0] * sin(angle) + vector[2] * cos(angle))
}
