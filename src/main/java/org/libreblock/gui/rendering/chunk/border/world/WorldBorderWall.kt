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

package org.libreblock.gui.rendering.chunk.border.world

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.border.WorldBorder
import org.libreblock.data.world.border.WorldBorderState
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.gui.rendering.textures.atlas.MipmapGenerator
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

/** Force-field wall values (spec rendering/world-border, statements 13 to 21). */
object WorldBorderWall {
    const val SOUTH = 0
    const val WEST = 1
    const val NORTH = 2
    const val EAST = 3

    const val INSET = 0.01
    const val SCROLL_PERIOD = 3000L
    const val MAX_MIP_LEVEL = 4

    const val GROWING = 0x40FF80
    const val SHRINKING = 0xFF3030
    const val STATIONARY = 0x20A0FF

    private val SIDES = intArrayOf(NORTH, SOUTH, WEST, EAST)

    fun alpha(border: WorldBorder, x: Double, z: Double, range: Double, partial: Float): Float {
        val minX = border.minX(partial)
        val maxX = border.maxX(partial)
        val minZ = border.minZ(partial)
        val maxZ = border.maxZ(partial)
        if (x < maxX - range && x > minX + range && z < maxZ - range && z > minZ + range) return 0.0f
        if (x < minX - range || x > maxX + range || z < minZ - range || z > maxZ + range) return 0.0f
        return (1.0 - border.getDistanceTo(x, z) / range).pow(4).coerceIn(0.0, 1.0).toFloat()
    }

    fun tint(state: WorldBorderState) = when (state) {
        WorldBorderState.GROWING -> GROWING
        WorldBorderState.SHRINKING -> SHRINKING
        WorldBorderState.STATIC -> STATIONARY
    }

    fun sides(border: WorldBorder, x: Double, z: Double, range: Double, partial: Float): IntArray {
        val distances = doubleArrayOf(z - border.minZ(partial), border.maxZ(partial) - z, x - border.minX(partial), border.maxX(partial) - x)
        return (0 until 4).sortedBy { distances[it] }.filter { distances[it] < range }.map { SIDES[it] }.toIntArray()
    }

    fun scroll(millis: Long) = (millis % SCROLL_PERIOD).toFloat() / SCROLL_PERIOD.toFloat()

    fun farDepth(range: Double, cloudRange: Int) = maxOf(4.0 * range, cloudRange * ChunkSize.SECTION_WIDTH_X.toDouble()).toFloat()

    fun maxMipLevel(width: Int, height: Int) = MipmapGenerator.level(width, height, MAX_MIP_LEVEL)

    fun source(tint: Int, alpha: Float, texel: FloatArray) = floatArrayOf(
        texel[0] * ((tint shr 16 and 0xFF) / 255.0f),
        texel[1] * ((tint shr 8 and 0xFF) / 255.0f),
        texel[2] * ((tint and 0xFF) / 255.0f),
        texel[3] * alpha,
    )

    class Geometry(border: WorldBorder, val camera: Vec3d, val range: Double, far: Float, partial: Float) {
        val minX = border.minX(partial)
        val maxX = border.maxX(partial)
        val minZ = border.minZ(partial)
        val maxZ = border.maxZ(partial)

        val e1x = maxX - INSET
        val e1z = maxZ - INSET
        val z0 = maxOf(floor(camera.z - range), minZ + INSET)
        val z1 = minOf(ceil(camera.z + range), e1z)
        val x0 = maxOf(floor(camera.x - range), minX + INSET)
        val x1 = minOf(ceil(camera.x + range), e1x)
        val ax = if (floor(x0).toLong() and 1L == 1L) 0.5f else 0.0f
        val az = if (floor(z0).toLong() and 1L == 1L) 0.5f else 0.0f
        val lx = (x1 - x0).toFloat()
        val lz = (z1 - z0).toFloat()
        val wx = lx / 2.0f
        val wz = lz / 2.0f
        val h = far
        val vTop = -(camera.y * 0.5 - floor(camera.y * 0.5)).toFloat()
        val vBottom = vTop + h

        fun isValid(border: WorldBorder, camera: Vec3d, partial: Float): Boolean {
            if (section(camera.x) != section(this.camera.x) || section(camera.y) != section(this.camera.y) || section(camera.z) != section(this.camera.z)) return false
            return border.minX(partial) == minX && border.maxX(partial) == maxX && border.minZ(partial) == minZ && border.maxZ(partial) == maxZ
        }

        /** x, y, z, u, v of the four vertices of a side. */
        fun quad(side: Int): FloatArray {
            val south = (e1z - z0).toFloat()
            val east = (e1x - x0).toFloat()
            return when (side) {
                SOUTH -> floatArrayOf(
                    0.0f, -h, south, ax, vBottom,
                    lx, -h, south, ax + wx, vBottom,
                    lx, h, south, ax + wx, vTop,
                    0.0f, h, south, ax, vTop,
                )
                WEST -> floatArrayOf(
                    0.0f, -h, 0.0f, az, vBottom,
                    0.0f, -h, lz, az + wz, vBottom,
                    0.0f, h, lz, az + wz, vTop,
                    0.0f, h, 0.0f, az, vTop,
                )
                NORTH -> floatArrayOf(
                    lx, -h, 0.0f, ax, vBottom,
                    0.0f, -h, 0.0f, ax + wx, vBottom,
                    0.0f, h, 0.0f, ax + wx, vTop,
                    lx, h, 0.0f, ax, vTop,
                )
                else -> floatArrayOf(
                    east, -h, lz, az, vBottom,
                    east, -h, 0.0f, az + wz, vBottom,
                    east, h, 0.0f, az + wz, vTop,
                    east, h, lz, az, vTop,
                )
            }
        }

        fun offset(origin: Vec3d) = Vec3f((x0 - origin.x).toFloat(), (-origin.y).toFloat(), (z0 - origin.z).toFloat())

        private fun section(value: Double) = floor(value).toLong() shr 4
    }
}
