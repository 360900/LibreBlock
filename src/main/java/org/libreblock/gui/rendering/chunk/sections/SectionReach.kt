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

import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import kotlin.math.abs

object SectionReach {

    fun isHorizontalCandidate(dx: Int, dz: Int, distance: Int): Boolean {
        val x = maxOf(0, abs(dx) - 1)
        val z = maxOf(0, abs(dz) - 1)
        return x * x + z * z < distance * distance
    }

    fun isCandidate(dx: Int, dz: Int, dy: Int, distance: Int) = abs(dy) <= distance && isHorizontalCandidate(dx, dz, distance)

    /** Every section containing a block within ±1 of [position] on each axis. */
    inline fun forEachMarked(position: BlockPosition, consumer: (SectionPosition) -> Unit) {
        for (x in ((position.x - 1) shr 4)..((position.x + 1) shr 4)) {
            for (y in ((position.y - 1) shr 4)..((position.y + 1) shr 4)) {
                for (z in ((position.z - 1) shr 4)..((position.z + 1) shr 4)) {
                    consumer(SectionPosition(x, y, z))
                }
            }
        }
    }
}
