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

package org.libreblock.gui.rendering.chunk.mesher.light

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.blend
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.blocksLight
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.emit
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.isFullCollision
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.isSolidRender
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.shade
import kotlin.math.floor

/**
 * Computes the brightness (0..255) and light (packed level * 16) of each corner of a terrain quad, in the quad's own corner order.
 */
class TerrainLighting(
    var access: TerrainLightAccess,
    var cardinal: CardinalLight = CardinalLight.DEFAULT,
) {
    val brightness = IntArray(4)
    val light = IntArray(4)

    private var state: BlockState? = null
    private var x = 0
    private var y = 0
    private var z = 0
    var smooth = false
        private set

    private val shades = FloatArray(4)
    private val lights = IntArray(4)
    private val corners = FloatArray(4)
    private val cornerLights = IntArray(4)
    private val blocks = BooleanArray(4)
    private val box = FloatArray(6)

    fun begin(state: BlockState, position: BlockPosition, smooth: Boolean) {
        this.state = state
        this.x = position.x
        this.y = position.y
        this.z = position.z
        this.smooth = smooth && state.luminance == 0
    }

    private fun lightAt(state: BlockState?, x: Int, y: Int, z: Int) = TerrainLightUtil.light(state, access.light(x, y, z))

    fun cardinalShade(direction: Directions?) = if (direction == null) 1.0f else cardinal[direction]

    /**
     * @param positions the corners in the quad's own order (12 floats)
     */
    fun light(positions: FloatArray, direction: Directions, cull: Directions?, shade: Directions?, emission: Int) {
        if (smooth) smooth(positions, direction, shade, emission) else flat(positions, direction, cull, shade, emission)
    }

    private fun isFaceCubic(positions: FloatArray, direction: Directions): Boolean {
        val axis = direction.axis.ordinal
        val min = minOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis])
        val max = maxOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis])
        if (min != max) return false
        val onFace = if (direction.negative) min < EPSILON else max > 1.0f - EPSILON
        return onFace || isFullCollision(state)
    }

    fun flat(positions: FloatArray, direction: Directions, cull: Directions?, shade: Directions?, emission: Int) {
        val brightness = (cardinalShade(shade) * 255.0f).toInt()
        val target = cull ?: if (isFaceCubic(positions, direction)) direction else null
        var light = if (target == null) lightAt(state, x, y, z) else lightAt(state, x + target.vector.x, y + target.vector.y, z + target.vector.z)
        light = emit(light, emission)
        this.brightness.fill(brightness)
        this.light.fill(light)
    }

    private fun isPartial(positions: FloatArray, direction: Directions): Boolean {
        for (axis in 0 until 3) {
            if (axis == direction.axis.ordinal) continue
            val min = minOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis])
            val max = maxOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis])
            if (min >= EPSILON || max <= 1.0f - EPSILON) return true
        }
        return false
    }

    fun smooth(positions: FloatArray, direction: Directions, shade: Directions?, emission: Int) {
        val cubic = isFaceCubic(positions, direction)
        val vector = direction.vector
        val bx = if (cubic) x + vector.x else x
        val by = if (cubic) y + vector.y else y
        val bz = if (cubic) z + vector.z else z
        val sides = SIDES[direction.ordinal]

        for (index in sides.indices) {
            val side = sides[index]
            val nx = bx + side.vector.x
            val ny = by + side.vector.y
            val nz = bz + side.vector.z
            val neighbour = access.state(nx, ny, nz)
            shades[index] = shade(neighbour)
            lights[index] = lightAt(neighbour, nx, ny, nz)
            blocks[index] = blocksLight(access.state(nx + vector.x, ny + vector.y, nz + vector.z))
        }

        var centreLight = lightAt(state, x, y, z)
        val front = access.state(x + vector.x, y + vector.y, z + vector.z)
        if (cubic || !isSolidRender(front)) centreLight = lightAt(front, x + vector.x, y + vector.y, z + vector.z)
        val centreShade = if (cubic) shade(access.state(bx, by, bz)) else shade(state)

        for (corner in 0 until 4) {
            val first = if (corner == 0 || corner == 3) 3 else 2
            val second = if (corner == 0 || corner == 1) 0 else 1
            val i = minOf(first, second)
            val j = maxOf(first, second)
            val diagonalShade: Float
            val diagonalLight: Int
            if (blocks[i] && blocks[j]) {
                diagonalShade = shades[0]
                diagonalLight = lights[0]
            } else {
                val dx = bx + sides[i].vector.x + sides[j].vector.x
                val dy = by + sides[i].vector.y + sides[j].vector.y
                val dz = bz + sides[i].vector.z + sides[j].vector.z
                val diagonal = access.state(dx, dy, dz)
                diagonalShade = shade(diagonal)
                diagonalLight = lightAt(diagonal, dx, dy, dz)
            }
            corners[corner] = (shades[first] + shades[second] + diagonalShade + centreShade) * 0.25f
            cornerLights[corner] = blend(lights[first], lights[second], diagonalLight, centreLight)
        }

        val cardinal = cardinalShade(shade)
        if (!isPartial(positions, direction)) {
            val order = ORDER[direction.ordinal]
            for (index in 0 until 4) {
                val corner = order[index]
                brightness[corner] = brightness(corners[index], cardinal)
                light[corner] = emit(cornerLights[index], emission)
            }
            return
        }
        for (axis in 0 until 3) {
            box[axis * 2 + 0] = minOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis])
            box[axis * 2 + 1] = maxOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis])
        }
        val weights = WEIGHTS[direction.ordinal]
        for (corner in 0 until 4) {
            var value = 0.0f
            var block = 0.0f
            var sky = 0.0f
            for (index in 0 until 4) {
                val code = weights[corner * 4 + index]
                val weight = value(box, code and 0x0F) * value(box, code shr 4)
                value += corners[index] * weight
                block += TerrainLightUtil.block(cornerLights[index]) * weight
                sky += TerrainLightUtil.sky(cornerLights[index]) * weight
            }
            brightness[corner] = brightness(value.coerceIn(0.0f, 1.0f), cardinal)
            light[corner] = emit((block.toInt() and 0xFF) or ((sky.toInt() and 0xFF) shl 16), emission)
        }
    }

    private fun value(box: FloatArray, code: Int): Float {
        val value = box[code and 0x07]
        return if (code and 0x08 != 0) 1.0f - value else value
    }

    private fun brightness(value: Float, cardinal: Float): Int {
        val byte = floor(value * 255.0f)
        return (byte * cardinal).toInt().coerceIn(0, 255)
    }

    companion object {
        const val EPSILON = 0.0001f

        private val SIDES = arrayOf(
            arrayOf(Directions.WEST, Directions.EAST, Directions.NORTH, Directions.SOUTH),
            arrayOf(Directions.EAST, Directions.WEST, Directions.NORTH, Directions.SOUTH),
            arrayOf(Directions.UP, Directions.DOWN, Directions.EAST, Directions.WEST),
            arrayOf(Directions.WEST, Directions.EAST, Directions.DOWN, Directions.UP),
            arrayOf(Directions.UP, Directions.DOWN, Directions.NORTH, Directions.SOUTH),
            arrayOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH),
        )

        private val ORDER = arrayOf(
            intArrayOf(0, 1, 2, 3),
            intArrayOf(2, 3, 0, 1),
            intArrayOf(3, 0, 1, 2),
            intArrayOf(0, 1, 2, 3),
            intArrayOf(3, 0, 1, 2),
            intArrayOf(1, 2, 3, 0),
        )

        // box values: W=x-, E=x+, D=y-, U=y+, N=z-, S=z+ (index into min/max pairs), primed = 1 - value
        private const val W = 0
        private const val E = 1
        private const val D = 2
        private const val U = 3
        private const val N = 4
        private const val S = 5
        private const val P = 0x08

        private fun pair(a: Int, b: Int) = a or (b shl 4)

        private fun table(vararg rows: Pair<Int, IntArray>): IntArray {
            val table = IntArray(16)
            for ((corner, weights) in rows) weights.copyInto(table, corner * 4)
            return table
        }

        private val WEIGHTS = arrayOf(
            table(
                0 to intArrayOf(pair(W or P, S), pair(W or P, S or P), pair(W, S or P), pair(W, S)),
                1 to intArrayOf(pair(W or P, N), pair(W or P, N or P), pair(W, N or P), pair(W, N)),
                2 to intArrayOf(pair(E or P, N), pair(E or P, N or P), pair(E, N or P), pair(E, N)),
                3 to intArrayOf(pair(E or P, S), pair(E or P, S or P), pair(E, S or P), pair(E, S)),
            ),
            table(
                2 to intArrayOf(pair(E, S), pair(E, S or P), pair(E or P, S or P), pair(E or P, S)),
                3 to intArrayOf(pair(E, N), pair(E, N or P), pair(E or P, N or P), pair(E or P, N)),
                0 to intArrayOf(pair(W, N), pair(W, N or P), pair(W or P, N or P), pair(W or P, N)),
                1 to intArrayOf(pair(W, S), pair(W, S or P), pair(W or P, S or P), pair(W or P, S)),
            ),
            table(
                3 to intArrayOf(pair(U, W or P), pair(U, W), pair(U or P, W), pair(U or P, W or P)),
                0 to intArrayOf(pair(U, E or P), pair(U, E), pair(U or P, E), pair(U or P, E or P)),
                1 to intArrayOf(pair(D, E or P), pair(D, E), pair(D or P, E), pair(D or P, E or P)),
                2 to intArrayOf(pair(D, W or P), pair(D, W), pair(D or P, W), pair(D or P, W or P)),
            ),
            table(
                0 to intArrayOf(pair(U, W or P), pair(U or P, W or P), pair(U or P, W), pair(U, W)),
                1 to intArrayOf(pair(D, W or P), pair(D or P, W or P), pair(D or P, W), pair(D, W)),
                2 to intArrayOf(pair(D, E or P), pair(D or P, E or P), pair(D or P, E), pair(D, E)),
                3 to intArrayOf(pair(U, E or P), pair(U or P, E or P), pair(U or P, E), pair(U, E)),
            ),
            table(
                3 to intArrayOf(pair(U, S), pair(U, S or P), pair(U or P, S or P), pair(U or P, S)),
                0 to intArrayOf(pair(U, N), pair(U, N or P), pair(U or P, N or P), pair(U or P, N)),
                1 to intArrayOf(pair(D, N), pair(D, N or P), pair(D or P, N or P), pair(D or P, N)),
                2 to intArrayOf(pair(D, S), pair(D, S or P), pair(D or P, S or P), pair(D or P, S)),
            ),
            table(
                1 to intArrayOf(pair(D or P, S), pair(D or P, S or P), pair(D, S or P), pair(D, S)),
                2 to intArrayOf(pair(D or P, N), pair(D or P, N or P), pair(D, N or P), pair(D, N)),
                3 to intArrayOf(pair(U or P, N), pair(U or P, N or P), pair(U, N or P), pair(U, N)),
                0 to intArrayOf(pair(U or P, S), pair(U or P, S or P), pair(U, S or P), pair(U, S)),
            ),
        )
    }
}
