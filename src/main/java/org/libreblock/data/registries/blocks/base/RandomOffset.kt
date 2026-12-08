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

package org.libreblock.data.registries.blocks.base

import de.bixilon.kmath.vec.vec3.d.Vec3d

/** Position-derived offset of a block, from its x and z only. */
class RandomOffset(
    val vertical: Boolean,
    val maxHorizontal: Float = 0.25f,
    val maxVertical: Float = 0.2f,
) {

    operator fun get(x: Int, z: Int): Vec3d {
        val seed = seed(x, z)
        val limit = maxHorizontal.toDouble()
        val y = if (vertical) (fraction(seed shr 4) - 1.0) * maxVertical else 0.0

        return Vec3d(((fraction(seed) - 0.5) * 0.5).coerceIn(-limit, limit), y, ((fraction(seed shr 8) - 0.5) * 0.5).coerceIn(-limit, limit))
    }

    companion object {

        fun seed(x: Int, z: Int): Long {
            var seed = (x * 3129871).toLong() xor (z * 116129781L)
            seed = seed * seed * 42317861L + seed * 11L
            return seed shr 16
        }

        private fun fraction(seed: Long) = ((seed and 0x0F).toInt() / 15.0f).toDouble()
    }
}
