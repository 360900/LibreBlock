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

package org.libreblock.data.registries.shapes

import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import java.util.concurrent.ConcurrentHashMap

/** One instance of each distinct shape the block states of every version keep (a few thousand); shapes are immutable, so the states share them. */
object ShapeInterner {
    private val shapes = ConcurrentHashMap<Any, Shape>()

    private data class Box(val minX: Double, val minY: Double, val minZ: Double, val maxX: Double, val maxY: Double, val maxZ: Double)

    private fun AABB.key() = Box(min.x, min.y, min.z, max.x, max.y, max.z)

    private fun intern(aabb: AABB) = shapes.getOrPut(aabb.key()) { aabb } as AABB

    fun intern(shape: Shape?): Shape? = when (shape) {
        is AABB -> intern(shape)
        is AABBList -> shapes.getOrPut(shape.aabbs.map { it.key() }) { AABBList(aabbs = Array(shape.aabbs.size) { intern(shape.aabbs[it]) }) }
        else -> shape
    }
}
