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

package org.libreblock.data.world.border

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kutil.exception.Broken
import org.libreblock.data.Axes
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import kotlin.math.ceil
import kotlin.math.floor

class WorldBorderShape(
    minX: Double,
    maxX: Double,
    minZ: Double,
    maxZ: Double,
) : Shape {
    val x0: Double = floor(minX)
    val x1: Double = ceil(maxX)
    val z0: Double = floor(minZ)
    val z1: Double = ceil(maxZ)
    val fillsAll: Boolean

    init {
        require(!x0.isNaN() && !x1.isNaN() && !z0.isNaN() && !z1.isNaN() && x0 <= x1 && z0 <= z1) {
            "Invalid world border shape bounds: x=[$x0, $x1], z=[$z0, $z1]"
        }
        fillsAll = x0 == x1 || z0 == z1
    }

    override fun intersects(other: AABB): Boolean {
        if (other.max.x - other.min.x < EPSILON || other.max.y - other.min.y < EPSILON || other.max.z - other.min.z < EPSILON) return false
        if (fillsAll) return true
        return x0 - other.min.x >= EPSILON || other.max.x - x1 >= EPSILON || z0 - other.min.z >= EPSILON || other.max.z - z1 >= EPSILON
    }

    override fun intersects(other: AABB, offset: BlockPosition): Boolean = intersects(other + offset)

    override fun plus(offset: Vec3d) = Broken()
    override fun plus(offset: Vec3i) = Broken()
    override fun plus(offset: BlockPosition) = Broken()
    override fun plus(offset: InChunkPosition) = Broken()
    override fun plus(offset: InSectionPosition) = Broken()

    override fun calculateMaxDistance(other: AABB, offset: Vec3d, maxDistance: Double, axis: Axes): Double {
        if (fillsAll || axis == Axes.Y || maxDistance == 0.0) return maxDistance
        if (other.min.y >= other.max.y) return maxDistance

        val minAxis: Double
        val maxAxis: Double
        val otherMin: Double
        val otherMax: Double
        val minCross: Double
        val maxCross: Double
        val crossMin: Double
        val crossMax: Double

        if (axis == Axes.X) {
            minAxis = x0; maxAxis = x1
            otherMin = other.min.x + offset.x; otherMax = other.max.x + offset.x
            minCross = z0; maxCross = z1
            crossMin = other.min.z + offset.z; crossMax = other.max.z + offset.z
        } else {
            minAxis = z0; maxAxis = z1
            otherMin = other.min.z + offset.z; otherMax = other.max.z + offset.z
            minCross = x0; maxCross = x1
            crossMin = other.min.x + offset.x; crossMax = other.max.x + offset.x
        }

        if (crossMin >= crossMax - EPSILON) return maxDistance
        val outsideCross = crossMin < minCross - EPSILON || crossMax > maxCross + EPSILON

        var distance = maxDistance
        if (distance > 0.0) {
            if (outsideCross && otherMax <= minAxis + EPSILON) {
                distance = minOf(distance, maxOf(0.0, minAxis - otherMax))
            }
            if (otherMax <= maxAxis + EPSILON) {
                distance = minOf(distance, maxOf(0.0, maxAxis - otherMax))
            }
        } else {
            if (outsideCross && otherMin >= maxAxis - EPSILON) {
                distance = maxOf(distance, minOf(0.0, maxAxis - otherMin))
            }
            if (otherMin >= minAxis - EPSILON) {
                distance = maxOf(distance, minOf(0.0, minAxis - otherMin))
            }
        }
        return distance
    }

    override fun raycast(position: Vec3d, direction: Vec3d) = Broken("Collision shape only")

    private companion object {
        const val EPSILON = 1.0E-7
    }
}
