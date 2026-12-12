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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import kotlin.math.floor

/** Placing a `minecraft:cushion` (item/client-behavior statement 29.12, entity/types "Placing a cushion"); the server-only overlap check is left out. */
object CushionPlacement {

    /** entity/types: the spawn box of a type of [width] × [height] with its bottom centre at ([x], [y], [z]); the half width is single precision. */
    fun box(x: Double, y: Double, z: Double, width: Float, height: Float): AABB {
        val half = (width / 2.0f).toDouble()
        return AABB(x - half, y, z - half, x + half, y + height.toDouble(), z + half)
    }

    /**
     * Step 4: an anchor below, an unburied bottom sliver and a block inside that does not suffocate.
     * [outline] gives the bounding box of a block's outline moved to its position (null when empty), [collisions] every block collision box meeting a region.
     */
    fun fits(box: AABB, outline: (BlockPosition) -> AABB?, collisions: (AABB) -> List<AABB>, suffocates: (BlockPosition) -> Boolean): Boolean {
        val bottom = box.min.y
        val maxX = Math.nextDown(box.max.x)
        val maxZ = Math.nextDown(box.max.z)
        val layer = AABB(box.min.x, bottom - 0.015625, box.min.z, maxX, bottom, maxZ)
        if (positions(Vec3d(box.min.x, bottom - 0.140625, box.min.z), Vec3d(maxX, bottom, maxZ)).none { outline(it)?.intersects(layer) == true }) return false
        val sliver = AABB(Math.nextUp(box.min.x), Math.nextUp(bottom), Math.nextUp(box.min.z), maxX, Math.nextDown(bottom + 0.015625), maxZ)
        if (covered(sliver, collisions(sliver))) return false
        val inner = AABB(Math.nextUp(box.min.x), Math.nextUp(box.min.y), Math.nextUp(box.min.z), maxX, Math.nextDown(box.max.y), maxZ)
        return positions(inner.min, inner.max).any { !suffocates(it) }
    }

    /** Whether [boxes] leave nothing of [region] with volume. */
    fun covered(region: AABB, boxes: List<AABB>): Boolean {
        val inside = boxes.filter { it.intersects(region) }
        fun cuts(axis: Axes) = (listOf(region.min[axis], region.max[axis]) + inside.flatMap { listOf(it.min[axis], it.max[axis]) })
            .filter { it >= region.min[axis] && it <= region.max[axis] }.distinct().sorted().zipWithNext().filter { (a, b) -> b > a }
        for ((x0, x1) in cuts(Axes.X)) for ((y0, y1) in cuts(Axes.Y)) for ((z0, z1) in cuts(Axes.Z)) {
            val x = (x0 + x1) / 2.0
            val y = (y0 + y1) / 2.0
            val z = (z0 + z1) / 2.0
            if (inside.none { x > it.min.x && x < it.max.x && y > it.min.y && y < it.max.y && z > it.min.z && z < it.max.z }) return false
        }
        return true
    }

    private fun positions(min: Vec3d, max: Vec3d): List<BlockPosition> {
        val from = BlockPosition(floor(min.x).toInt(), floor(min.y).toInt(), floor(min.z).toInt())
        val to = BlockPosition(floor(max.x).toInt(), floor(max.y).toInt(), floor(max.z).toInt())
        return (from.x..to.x).flatMap { x -> (from.y..to.y).flatMap { y -> (from.z..to.z).map { z -> BlockPosition(x, y, z) } } }
    }
}
