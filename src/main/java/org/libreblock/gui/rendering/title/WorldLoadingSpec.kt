/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.title

/** Chunk status map and integrated server progress of the world loading screen (spec ui/title-loading, statements 21 and 22); colors, text and bar live in ScreenSpec.Terrain. */
object WorldLoadingSpec {
    const val LOADING_RADIUS = 17
    const val DEBUG_RADIUS = 27

    data class Cell(val x: Int, val z: Int, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /** Chunk status map of radius [radius] centered at ([centerX], [centerY]). */
    class ChunkMap(val centerX: Int, val centerY: Int, val size: Int, val margin: Int, val radius: Int, val marker: Boolean) {
        val step = size + margin
        val diameter = 2 * radius + 1
        val span = diameter * step - margin
        val x0 = centerX - span / 2
        val y0 = centerY - span / 2
        val markerHalf = step / 2 + 1

        /** Cell of the chunk [x] and [z] steps from the top left chunk. */
        fun cell(x: Int, z: Int) = Cell(x - radius, z - radius, x0 + x * step, y0 + z * step, x0 + x * step + size, y0 + z * step + size)

        companion object {
            fun loading(width: Int, height: Int) = ChunkMap(width / 2, height / 2, 2, 0, LOADING_RADIUS, false)
            fun debug(centerX: Int, centerY: Int) = ChunkMap(centerX, centerY, 3, 2, DEBUG_RADIUS, true)
        }
    }

    /** Integrated server load progress weights (statement 22). */
    class ServerProgress(initialChunks: Int) {
        val total = PREPARATION + initialChunks + PLAYER_CHUNKS
        var finalized = PREPARATION
            private set
        var segment = initialChunks
            private set

        fun playerChunks() {
            finalized += segment
            segment = PLAYER_CHUNKS
        }

        fun progress(loaded: Int, stageTotal: Int): Float {
            val fraction = if (stageTotal == 0) 0.0f else loaded.toFloat() / stageTotal
            return (finalized + fraction * segment) / total
        }

        companion object {
            const val PREPARATION = 10
            const val PLAYER_CHUNKS = 49
        }
    }
}
