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

package org.libreblock.data.world.markers

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition

/** Markers of `minecraft:game_test_highlight_pos`, rendering/block-breaking-outline rule 24. */
class GameTestHighlights {
    data class Highlight(val absolute: BlockPosition, val text: String, val expiry: Long) {
        val box get() = AABB(absolute.x - INFLATION, absolute.y - INFLATION, absolute.z - INFLATION, absolute.x + 1 + INFLATION, absolute.y + 1 + INFLATION, absolute.z + 1 + INFLATION)
        val textPosition get() = Vec3d(absolute.x + 0.5, absolute.y + 1.2, absolute.z + 0.5)
    }

    private val markers = LinkedHashMap<BlockPosition, Highlight>()

    @Synchronized
    fun add(absolute: BlockPosition, relative: BlockPosition, now: Long = now()) {
        markers[absolute] = Highlight(absolute, "${relative.x}, ${relative.y}, ${relative.z}", now + DURATION)
    }

    /** Removes expired markers and returns the others. */
    @Synchronized
    fun extract(now: Long = now()): List<Highlight> {
        markers.values.removeIf { now > it.expiry }
        return markers.values.toList()
    }

    @Synchronized
    fun clear() = markers.clear()

    companion object {
        const val COLOR = 0x6000FF00
        const val DURATION = 10000L
        const val INFLATION = 0.02
        const val TEXT_SCALE = 0.16f
        const val TEXT_COLOR = 0xFFFFFFFF.toInt()

        fun now() = System.nanoTime() / 1_000_000L
    }
}
