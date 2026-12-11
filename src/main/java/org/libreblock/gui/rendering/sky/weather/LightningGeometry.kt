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

package org.libreblock.gui.rendering.sky.weather

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.util.math.LegacyRandom

/** Lightning bolt segments, layers and branches (rendering/sky, rule 56). */
object LightningGeometry {
    const val SEGMENTS = 8
    const val LAYERS = 4
    const val RED = 0.45f
    const val GREEN = 0.45f
    const val BLUE = 0.5f
    const val ALPHA = 0.3f

    private val BRANCHES = arrayOf(Branch(7, 0, 11, 5), Branch(6, 4, 31, 15), Branch(5, 3, 31, 15))
    private val SIDES = arrayOf(intArrayOf(-1, -1, 1, -1), intArrayOf(1, -1, 1, 1), intArrayOf(1, 1, -1, 1), intArrayOf(-1, 1, -1, -1))

    private class Branch(val first: Int, val last: Int, val bound: Int, val half: Int)

    data class Segment(val k: Int, val topX: Float, val topZ: Float, val topRadius: Float, val bottomX: Float, val bottomZ: Float, val bottomRadius: Float)

    /** The segments of every layer and branch; [source] creates a fresh bounded-integer source from the bolt seed. */
    fun segments(source: () -> (Int) -> Int): List<Segment> {
        val initial = source()
        val stored = Array(SEGMENTS) { IntArray(2) }
        var x = 0
        var z = 0
        for (k in SEGMENTS - 1 downTo 0) {
            stored[k][0] = x
            stored[k][1] = z
            x += initial(11) - 5
            z += initial(11) - 5
        }
        val result = ArrayList<Segment>(LAYERS * 14)
        for (layer in 0 until LAYERS) {
            val draw = source()
            val base = 0.1f + 0.2f * layer
            for ((index, branch) in BRANCHES.withIndex()) {
                var currentX = stored[branch.first][0] - x
                var currentZ = stored[branch.first][1] - z
                for (k in branch.first downTo branch.last) {
                    val topX = currentX
                    val topZ = currentZ
                    currentX += draw(branch.bound) - branch.half
                    currentZ += draw(branch.bound) - branch.half
                    val top = if (index == 0) base * (0.1f * k + 1.0f) else base
                    val bottom = if (index == 0) base * (0.1f * (k - 1) + 1.0f) else base
                    result += Segment(k, topX.toFloat(), topZ.toFloat(), top, currentX.toFloat(), currentZ.toFloat(), bottom)
                }
            }
        }
        return result
    }

    fun segments(seed: Long) = segments { LegacyRandom(seed)::nextInt }

    /** The four side quads of a segment, each listing bottom right, top right, top left, bottom left. */
    fun quads(segment: Segment): List<Vec3f> {
        val bottomY = 16.0f * segment.k
        val topY = bottomY + 16.0f
        val result = ArrayList<Vec3f>(16)
        for (side in SIDES) {
            result += Vec3f(segment.bottomX + side[0] * segment.bottomRadius, bottomY, segment.bottomZ + side[1] * segment.bottomRadius)
            result += Vec3f(segment.topX + side[0] * segment.topRadius, topY, segment.topZ + side[1] * segment.topRadius)
            result += Vec3f(segment.topX + side[2] * segment.topRadius, topY, segment.topZ + side[3] * segment.topRadius)
            result += Vec3f(segment.bottomX + side[2] * segment.bottomRadius, bottomY, segment.bottomZ + side[3] * segment.bottomRadius)
        }
        return result
    }

    /** Fog fades the bolt color including alpha instead of mixing toward the fog color. */
    fun fade(fog: Float) = floatArrayOf(RED * (1.0f - fog), GREEN * (1.0f - fog), BLUE * (1.0f - fog), ALPHA * (1.0f - fog))
}
