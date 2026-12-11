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

package org.libreblock.gui.rendering.particle

import java.util.*
import kotlin.math.ln
import kotlin.math.sqrt

/** The random source of spec `rendering/particles`, rule 17: the 48-bit generator with a single-precision double draw. */
open class ParticleRandom : Random {
    private var gaussian = 0.0
    private var hasGaussian = false

    constructor() : super()
    constructor(seed: Long) : super(seed)

    @Synchronized
    override fun setSeed(seed: Long) {
        super.setSeed(seed)
        hasGaussian = false
    }

    override fun nextDouble(): Double = (((next(26).toLong() shl 27) + next(27)).toFloat() * DOUBLE_UNIT).toDouble()

    @Synchronized
    override fun nextGaussian(): Double {
        if (hasGaussian) {
            hasGaussian = false
            return gaussian
        }
        while (true) {
            val x = 2.0 * nextDouble() - 1.0
            val y = 2.0 * nextDouble() - 1.0
            val s = x * x + y * y
            if (s >= 1.0 || s == 0.0) continue
            val m = sqrt(-2.0 * ln(s) / s)
            gaussian = y * m
            hasGaussian = true
            return x * m
        }
    }

    companion object {
        private val DOUBLE_UNIT = Math.scalb(1.0f, -53)

        /** The double draw of rule 17 from the raw 26-bit and 27-bit draws. */
        fun double(high: Int, low: Int) = (((high.toLong() shl 27) + low).toFloat() * DOUBLE_UNIT).toDouble()
    }
}
