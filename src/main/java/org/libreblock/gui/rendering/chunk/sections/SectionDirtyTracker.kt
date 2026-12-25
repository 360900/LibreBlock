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

import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import java.lang.Math.floorMod

/** Dirty flags of the (2E + 1)² columns around the camera column, all layers. */
class SectionDirtyTracker(
    val distance: Int,
    val minSection: Int,
    val sections: Int,
) {
    val width = 2 * distance + 1
    private val xs = IntArray(width * width)
    private val zs = IntArray(width * width)
    private val set = BooleanArray(width * width)
    private val flags = ByteArray(width * width * sections)
    var center: ChunkPosition? = null
        private set

    private fun slot(x: Int, z: Int) = floorMod(x, width) + floorMod(z, width) * width

    private fun index(position: SectionPosition): Int {
        val center = center ?: return -1
        if (position.y < minSection || position.y >= minSection + sections) return -1
        if (position.x - center.x !in -distance..distance || position.z - center.z !in -distance..distance) return -1
        val slot = slot(position.x, position.z)
        if (!set[slot] || xs[slot] != position.x || zs[slot] != position.z) return -1
        return slot * sections + position.y - minSection
    }

    /** Moves the window to [center]; every slot whose column changes becomes dirty, [discarded] gets the column it held. */
    @Synchronized
    fun recenter(center: ChunkPosition, discarded: (ChunkPosition) -> Unit) {
        if (center == this.center) return
        this.center = center
        for (x in center.x - distance..center.x + distance) {
            for (z in center.z - distance..center.z + distance) {
                val slot = slot(x, z)
                if (set[slot] && xs[slot] == x && zs[slot] == z) continue
                if (set[slot]) discarded(ChunkPosition(xs[slot], zs[slot]))
                set[slot] = true
                xs[slot] = x
                zs[slot] = z
                flags.fill(DIRTY, slot * sections, (slot + 1) * sections)
            }
        }
    }

    @Synchronized
    operator fun contains(position: SectionPosition) = index(position) >= 0

    @Synchronized
    fun mark(position: SectionPosition, playerCaused: Boolean) {
        val index = index(position)
        if (index < 0) return
        val previous = flags[index].toInt()
        val caused = playerCaused || previous == DIRTY_PLAYER.toInt()
        flags[index] = if (caused) DIRTY_PLAYER else DIRTY
    }

    @Synchronized
    fun isDirty(position: SectionPosition) = index(position).let { it >= 0 && flags[it] != CLEAN }

    @Synchronized
    fun isPlayerCaused(position: SectionPosition) = index(position).let { it >= 0 && flags[it] == DIRTY_PLAYER }

    @Synchronized
    fun clean(position: SectionPosition) {
        val index = index(position)
        if (index >= 0) flags[index] = CLEAN
    }

    private companion object {
        const val CLEAN: Byte = 0
        const val DIRTY: Byte = 1
        const val DIRTY_PLAYER: Byte = 3
    }
}
