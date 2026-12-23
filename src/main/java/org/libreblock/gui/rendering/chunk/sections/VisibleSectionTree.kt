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


package org.libreblock.gui.rendering.chunk.sections

import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.camera.frustum.FrustumResults
import kotlin.math.abs

/** Octree of the reachable non-empty sections around the camera section, giving the visible list order. */
class VisibleSectionTree(
    val center: SectionPosition,
    distance: Int,
    minY: Int,
    sections: Int,
) {
    val size = Integer.highestOneBit(2 * distance + 1).let { if (it == 2 * distance + 1) it else it shl 1 }
    val length = 16 * size
    val minX = 16 * center.x - 16 * distance
    val minY = if (size >= sections) minY else 16 * center.y - 16 * distance
    val minZ = 16 * center.z - 16 * distance
    val px = 16 * center.x + 8
    val py = 16 * center.y + 8
    val pz = 16 * center.z + 8

    private val root = Box(minX, this.minY, minZ, length)

    @get:Synchronized
    var count = 0
        private set

    @Synchronized
    fun add(position: SectionPosition): Boolean {
        val ox = position.x * 16
        val oy = position.y * 16
        val oz = position.z * 16
        if (ox < minX || ox >= minX + length || oy < minY || oy >= minY + length || oz < minZ || oz >= minZ + length) return false
        if (!root.add(position, ox, oy, oz)) return false
        count++
        return true
    }

    /** Appends every section whose box touches [frustum] in traversal order: depth first, children by ascending index. */
    @Synchronized
    fun collect(frustum: (minX: Int, minY: Int, minZ: Int, maxX: Int, maxY: Int, maxZ: Int) -> FrustumResults, out: MutableList<SectionPosition>) {
        root.collect(frustum, false, out)
    }

    fun childIndex(minX: Int, minY: Int, minZ: Int, length: Int, ox: Int, oy: Int, oz: Int): Int {
        val half = length / 2
        val cx = minX + half
        val cy = minY + half
        val cz = minZ + half
        val dx = px - cx
        val dy = py - cy
        val dz = pz - cz
        val ax = abs(dx)
        val ay = abs(dy)
        val az = abs(dz)
        val wx: Int
        val wy: Int
        val wz: Int
        if (ax > ay && ax > az) {
            wx = 4; if (ay > az) { wy = 2; wz = 1 } else { wz = 2; wy = 1 }
        } else if (ay > ax && ay > az) {
            wy = 4; if (ax > az) { wx = 2; wz = 1 } else { wz = 2; wx = 1 }
        } else {
            wz = 4; if (ax > ay) { wx = 2; wy = 1 } else { wy = 2; wx = 1 }
        }
        var index = 0
        if ((ox - cx < 0) != (dx < 0)) index += wx
        if ((oy - cy < 0) != (dy < 0)) index += wy
        if ((oz - cz < 0) != (dz < 0)) index += wz
        return index
    }

    /** Visits the bounds of the occupied octree boxes, parents before children. */
    @Synchronized
    fun forEachBox(visit: (minX: Int, minY: Int, minZ: Int, length: Int) -> Unit) {
        if (count > 0) root.forEachBox(visit)
    }

    private inner class Box(val minX: Int, val minY: Int, val minZ: Int, val length: Int) {
        private val boxes = if (length > LEAF) arrayOfNulls<Box>(8) else null
        private val sections = if (length > LEAF) null else arrayOfNulls<SectionPosition>(8)

        fun forEachBox(visit: (Int, Int, Int, Int) -> Unit) {
            visit(minX, minY, minZ, length)
            boxes?.forEach { it?.forEachBox(visit) }
        }

        fun add(position: SectionPosition, ox: Int, oy: Int, oz: Int): Boolean {
            val index = childIndex(minX, minY, minZ, length, ox, oy, oz)
            if (sections != null) {
                if (sections[index] != null) return false
                sections[index] = position
                return true
            }
            val half = length / 2
            val box = boxes!![index] ?: Box(
                if (ox < minX + half) minX else minX + half,
                if (oy < minY + half) minY else minY + half,
                if (oz < minZ + half) minZ else minZ + half,
                half,
            ).also { boxes[index] = it }
            return box.add(position, ox, oy, oz)
        }

        fun collect(frustum: (Int, Int, Int, Int, Int, Int) -> FrustumResults, inside: Boolean, out: MutableList<SectionPosition>) {
            var inside = inside
            if (!inside) {
                when (frustum(minX, minY, minZ, minX + length, minY + length, minZ + length)) {
                    FrustumResults.OUTSIDE -> return
                    FrustumResults.FULLY_INSIDE -> inside = true
                    FrustumResults.PARTLY_INSIDE -> Unit
                }
            }
            if (sections != null) {
                for (section in sections) {
                    if (section == null) continue
                    if (!inside) {
                        val x = section.x * 16
                        val y = section.y * 16
                        val z = section.z * 16
                        if (frustum(x, y, z, x + 16, y + 16, z + 16) == FrustumResults.OUTSIDE) continue
                    }
                    out += section
                }
                return
            }
            for (box in boxes!!) box?.collect(frustum, inside, out)
        }
    }

    private companion object {
        const val LEAF = 32
    }
}
