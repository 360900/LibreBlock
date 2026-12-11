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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.util.math.LegacyRandom
import org.libreblock.util.math.SineTable
import kotlin.math.PI

/** The End's 600-tick flash cycle (rendering/sky, rule 16). */
class EndFlash {
    private var seed = 0L
    var offset = 0
        private set
    var duration = 0
        private set
    var xAngle = 0.0f
        private set
    var yAngle = 0.0f
        private set
    var intensity = 0.0f
        private set
    var previous = 0.0f
        private set

    /** Advances to [time] of the End's default clock; true when a flash starts on this tick. */
    fun tick(time: Long): Boolean {
        val quotient = Math.floorDiv(time, PERIOD.toLong())
        if (quotient != seed) {
            seed = quotient
            val random = LegacyRandom(quotient)
            random.nextFloat()
            offset = random.nextInt(201)
            duration = 100 + random.nextInt(minOf(380, PERIOD - offset) - 100 + 1)
            xAngle = -60.0f + random.nextFloat() * 70.0f
            yAngle = -180.0f + random.nextFloat() * 360.0f
        }
        previous = intensity
        intensity = intensity(Math.floorMod(time, PERIOD.toLong()).toInt(), offset, duration)
        return intensity > 0.0f && previous <= 0.0f
    }

    fun intensity(partial: Float) = previous + partial * (intensity - previous)

    /** Unit direction of the flash, used by its sound (table sine). */
    fun direction(): Vec3d {
        val pitch = xAngle * (PI / 180.0)
        val yaw = yAngle * (PI / 180.0)
        val cosPitch = SineTable.cos(pitch).toDouble()
        return Vec3d(-SineTable.sin(yaw) * cosPitch, -SineTable.sin(pitch).toDouble(), SineTable.cos(yaw) * cosPitch)
    }

    companion object {
        const val PERIOD = 600

        fun intensity(time: Int, offset: Int, duration: Int): Float {
            if (time < offset || time > offset + duration) return 0.0f
            return SineTable.sin((PI.toFloat() * (time - offset).toFloat() / duration.toFloat()).toDouble())
        }
    }
}
