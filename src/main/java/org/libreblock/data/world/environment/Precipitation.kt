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

package org.libreblock.data.world.environment

import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.util.math.LegacyRandom
import kotlin.math.floor
import kotlin.math.sqrt

/** A two-dimensional simplex generator (rendering/sky, Data and identifiers). */
class SimplexNoise(random: LegacyRandom) {
    val permutation = IntArray(256) { it }

    init {
        repeat(3) { random.nextDouble() }
        for (i in 0 until 256) {
            val j = i + random.nextInt(256 - i)
            val swap = permutation[i]
            permutation[i] = permutation[j]
            permutation[j] = swap
        }
    }

    private fun p(index: Int) = permutation[index and 0xFF]

    private fun corner(gradient: Int, x: Double, z: Double): Double {
        val q = 0.5 - x * x - z * z
        if (q < 0.0) return 0.0
        val q2 = q * q
        return q2 * q2 * (GRADIENTS[gradient * 2] * x + GRADIENTS[gradient * 2 + 1] * z)
    }

    fun gradients(i: Int, j: Int, i1: Int, j1: Int): IntArray {
        val ii = i and 0xFF
        val jj = j and 0xFF
        return intArrayOf(p(ii + p(jj)) % 12, p(ii + i1 + p(jj + j1)) % 12, p(ii + 1 + p(jj + 1)) % 12)
    }

    fun value(x: Double, z: Double): Float {
        val s = (x + z) * F2
        val i = floor(x + s).toInt()
        val j = floor(z + s).toInt()
        val t = (i + j) * G2
        val x0 = x - (i - t)
        val z0 = z - (j - t)
        val (i1, j1) = if (x0 > z0) 1 to 0 else 0 to 1
        val x1 = x0 - i1 + G2
        val z1 = z0 - j1 + G2
        val x2 = x0 - 1.0 + 2.0 * G2
        val z2 = z0 - 1.0 + 2.0 * G2
        val (g0, g1, g2) = gradients(i, j, i1, j1).let { Triple(it[0], it[1], it[2]) }
        return (70.0 * (corner(g0, x0, z0) + corner(g1, x1, z1) + corner(g2, x2, z2))).toFloat()
    }

    companion object {
        private val F2 = 0.5 * (sqrt(3.0) - 1.0)
        private val G2 = (3.0 - sqrt(3.0)) / 6.0
        private val GRADIENTS = doubleArrayOf(1.0, 1.0, -1.0, 1.0, 1.0, -1.0, -1.0, -1.0, 1.0, 0.0, -1.0, 0.0, 1.0, 0.0, -1.0, 0.0, 0.0, 1.0, 0.0, -1.0, 0.0, 1.0, 0.0, -1.0, 1.0, 1.0, 0.0, -1.0, -1.0, 1.0, 0.0, -1.0)
    }
}

/** Biome precipitation at a position from the surface temperature (rendering/sky, rule 52). */
object Precipitation {
    val HEIGHT = SimplexNoise(LegacyRandom(1234))
    val FROZEN = LegacyRandom(3456).let { random -> Array(3) { SimplexNoise(random) } }
    val BIOME_INFO = SimplexNoise(LegacyRandom(2345))

    fun stack(n1: Float, n2: Float, n3: Float): Float {
        var value = 0.0f
        value += 0.14285715f * n1
        value += 0.2857143f * n2
        value += 0.5714286f * n3
        return value
    }

    fun frozen(x: Double, z: Double) = stack(FROZEN[0].value(x, z), FROZEN[1].value(0.5 * x, 0.5 * z), FROZEN[2].value(0.25 * x, 0.25 * z))

    /** The frozen temperature modifier: [small] is only read when large + edge is below 0.3. */
    fun frozen(base: Float, stack: Float, edge: Float, small: () -> Float): Float {
        val large = (stack * 7.0f).toDouble()
        if (large + edge.toDouble() >= 0.3) return base
        return if (small().toDouble() < 0.8) 0.2f else base
    }

    fun temperature(base: Float, frozen: Boolean, x: Int, y: Int, z: Int, seaLevel: Int, noise: (Double, Double) -> Float = HEIGHT::value): Float {
        var temperature = base
        if (frozen) temperature = frozen(base, frozen(x * 0.05, z * 0.05), BIOME_INFO.value(x * 0.2, z * 0.2)) { BIOME_INFO.value(x * 0.09, z * 0.09) }
        val limit = seaLevel + 17
        if (y > limit) temperature -= (noise((x / 8.0f).toDouble(), (z / 8.0f).toDouble()) * 8.0f + y - limit) * 0.05f / 40.0f
        return temperature
    }

    fun of(temperature: Float) = if (temperature >= 0.15f) BiomePrecipitation.RAIN else BiomePrecipitation.SNOW

    fun at(biome: Biome?, x: Int, y: Int, z: Int, seaLevel: Int): BiomePrecipitation? {
        if (biome == null || !biome.hasPrecipitation) return null
        return of(temperature(biome.temperature, biome.frozen, x, y, z, seaLevel))
    }

    fun at(world: World, x: Int, y: Int, z: Int): BiomePrecipitation? {
        if (world.chunks[ChunkPosition(x shr 4, z shr 4)] == null) return null
        return at(world.biomes.lookup(BlockPosition(x, y, z)), x, y, z, world.seaLevel)
    }

    /** The motion-blocking heightmap: the first free Y above the column, or the minimum Y. */
    fun height(world: World, x: Int, z: Int): Int {
        if (!BlockPosition.isValidColumn(x, z)) return world.seaLevel + 1
        val minY = world.dimension.minY
        val map = world.chunks[ChunkPosition(x shr 4, z shr 4)]?.heightmaps?.get(MOTION_BLOCKING) ?: return minY
        return map[((z and 0x0F) shl 4) or (x and 0x0F)] + minY
    }

    const val MOTION_BLOCKING = 4
}
