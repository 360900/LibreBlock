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

package org.libreblock.data.world.container.block.occlusion

import de.bixilon.kutil.bit.set.ArrayBitSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.cube.CubeDirections
import org.libreblock.data.world.chunk.ChunkSize

/**
 * 6x6 face-to-face visibility matrix of a section mesh (spec world/client-chunks 6.7).
 * Bit `(a.ordinal * 6 + b.ordinal)` is set iff face [a] can see face [b], including a == b.
 */
@JvmInline
value class FaceVisibility(val bits: Long) {
    val missing get() = bits == MISSING_BITS

    fun canSee(from: Directions, to: Directions): Boolean {
        return ((bits ushr (from.ordinal * 6 + to.ordinal)) and 1L) != 0L
    }

    fun toPairOcclusion(): BooleanArray {
        return BooleanArray(CubeDirections.CUBE_DIRECTION_COMBINATIONS) { index ->
            val pair = CubeDirections.PAIRS[index]
            !canSee(pair.a, pair.b)
        }
    }

    companion object {
        const val ALL_BITS = (1L shl 36) - 1L
        private const val MISSING_BITS = -1L
        const val OPEN_THRESHOLD = 256

        val ALL = FaceVisibility(ALL_BITS)
        val NONE = FaceVisibility(0L)

        /** There is no mesh; a null would box every other value. */
        val MISSING = FaceVisibility(MISSING_BITS)

        fun compute(solid: ArrayBitSet, solidCount: Int): FaceVisibility {
            if (solidCount < OPEN_THRESHOLD) return ALL
            if (solidCount >= ChunkSize.BLOCKS_PER_SECTION) return NONE

            val visited = BooleanArray(ChunkSize.BLOCKS_PER_SECTION)
            val queue = IntArray(ChunkSize.BLOCKS_PER_SECTION)
            var result = 0L

            for (start in 0 until ChunkSize.BLOCKS_PER_SECTION) {
                if (visited[start] || solid[start]) continue
                // Only flood-fill starting from boundary cells; interior pockets touch no face.
                val sx = start and 0x0F
                val sz = (start ushr 4) and 0x0F
                val sy = (start ushr 8) and 0x0F
                if (sx != 0 && sx != 15 && sy != 0 && sy != 15 && sz != 0 && sz != 15) continue

                var head = 0
                var tail = 0
                visited[start] = true
                queue[tail++] = start
                var faces = 0

                while (head < tail) {
                    val idx = queue[head++]
                    val x = idx and 0x0F
                    val z = (idx ushr 4) and 0x0F
                    val y = (idx ushr 8) and 0x0F

                    if (y == 0) faces = faces or (1 shl Directions.O_DOWN)
                    if (y == 15) faces = faces or (1 shl Directions.O_UP)
                    if (z == 0) faces = faces or (1 shl Directions.O_NORTH)
                    if (z == 15) faces = faces or (1 shl Directions.O_SOUTH)
                    if (x == 0) faces = faces or (1 shl Directions.O_WEST)
                    if (x == 15) faces = faces or (1 shl Directions.O_EAST)

                    if (x > 0) {
                        val n = idx - 1
                        if (!visited[n] && !solid[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (x < 15) {
                        val n = idx + 1
                        if (!visited[n] && !solid[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (z > 0) {
                        val n = idx - 16
                        if (!visited[n] && !solid[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (z < 15) {
                        val n = idx + 16
                        if (!visited[n] && !solid[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (y > 0) {
                        val n = idx - 256
                        if (!visited[n] && !solid[n]) { visited[n] = true; queue[tail++] = n }
                    }
                    if (y < 15) {
                        val n = idx + 256
                        if (!visited[n] && !solid[n]) { visited[n] = true; queue[tail++] = n }
                    }
                }

                if (faces != 0) {
                    for (a in 0 until 6) {
                        if ((faces and (1 shl a)) == 0) continue
                        for (b in 0 until 6) {
                            if ((faces and (1 shl b)) == 0) continue
                            result = result or (1L shl (a * 6 + b))
                        }
                    }
                }
            }
            return FaceVisibility(result)
        }
    }
}
