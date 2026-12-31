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

import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.util.math.LegacyRandom
import kotlin.math.sqrt

/** Rain and snow sheet columns, their alpha, light and texture offsets (rendering/sky, rules 48 to 51). */
object WeatherSheets {
    const val RAIN_ALPHA = 1.0f
    const val SNOW_ALPHA = 0.8f

    /** Column offsets around the camera block: z ascending outside, x ascending inside. */
    fun columns(radius: Int): List<Pair<Int, Int>> {
        val result = ArrayList<Pair<Int, Int>>((2 * radius + 1) * (2 * radius + 1))
        for (z in -radius..radius) for (x in -radius..radius) result += x to z
        return result
    }

    /** Half-widths along x and z; not numbers at the camera's own column. */
    fun halfWidths(dx: Int, dz: Int): Pair<Float, Float> {
        val distance = sqrt((dx * dx + dz * dz).toFloat())
        return (-dz / (2.0f * distance)) to (dx / (2.0f * distance))
    }

    fun alpha(base: Float, distanceSquared: Double, radius: Int, rain: Float): Float {
        val t = minOf(distanceSquared / (radius * radius).toDouble(), 1.0).toFloat()
        return (base + t * (0.5f - base)) * rain
    }

    fun seed(x: Int, z: Int): Long = ((x * x * 3121 + x * 45238971) xor (z * z * 418711 + z * 13761)).toLong()

    /** Vertical rain texture offset of a column (rule 50). */
    fun rainOffset(x: Int, z: Int, gameTime: Long, partial: Float, speed: Float): Float {
        val time = Math.floorMod(gameTime, 131072L).toInt()
        val k = (x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761) and 0xFF
        return (-((time + k + partial) / 32.0f) * speed) % 32.0f
    }

    fun rainSpeed(x: Int, z: Int, random: LegacyRandom = LegacyRandom()): Float {
        random.setSeed(seed(x, z))
        return 3.0f + random.nextFloat()
    }

    /** Horizontal and vertical snow texture offsets of a column (rule 51). */
    fun snowOffset(x: Int, z: Int, gameTime: Long, partial: Float, random: LegacyRandom = LegacyRandom()): Pair<Float, Float> {
        random.setSeed(seed(x, z))
        val time = Math.floorMod(gameTime, 131072L) + partial.toDouble()
        val horizontal = random.nextDouble() + time * 0.01 * random.nextGaussian()
        val vertical = -((Math.floorMod(gameTime, 512L) + partial) / 512.0f) + random.nextDouble() + time * random.nextGaussian() * 0.001
        return horizontal.toFloat() to vertical.toFloat()
    }

    /** Texture v of the two top and the two bottom vertices: [bottom] and [top] are the column heights. */
    fun v(bottom: Int, top: Int, offset: Float) = (bottom * 0.25f + offset) to (top * 0.25f + offset)

    fun snowLight(level: Int) = (3 * level + 15) / 4

    /** The weight of the next texel for a light level on one texture axis, sampled linearly; the level's own texel has the rest. */
    private fun nextWeight(level: Int) = if (level >= 15) 0.0f else level / 255.0f

    /** The light texture sampled at [block] and [sky] with linear filtering: [texel] returns a channel triple. */
    fun light(block: Int, sky: Int, texel: (Int, Int) -> FloatArray): FloatArray {
        val nextBlock = nextWeight(block)
        val nextSky = nextWeight(sky)
        val result = FloatArray(3)
        for (index in 0 until 4) {
            val ownBlock = index < 2
            val ownSky = index and 1 == 0
            val weight = (if (ownBlock) 1.0f - nextBlock else nextBlock) * (if (ownSky) 1.0f - nextSky else nextSky)
            if (weight == 0.0f) continue
            val color = texel(if (ownBlock) block else minOf(block + 1, 15), if (ownSky) sky else minOf(sky + 1, 15))
            for (channel in 0 until 3) result[channel] += weight * color[channel]
        }
        return result
    }
}

/** Rain splash particle attempts and the rain sound test (rendering/sky, rules 53 and 54). */
object RainSplash {
    fun attempts(rain: Float, radius: Int, setting: ParticleStatuses): Int {
        val area = (2 * radius + 1) * (2 * radius + 1)
        val attempts = (0.225f * area * rain * rain).toInt()
        return if (setting == ParticleStatuses.DECREASED) attempts / 2 else attempts
    }

    /** Draws against the counter; returns whether the sound plays and the new counter. */
    fun sound(counter: Int, draw: Int): Pair<Boolean, Int> = if (draw < counter) true to 0 else false to counter + 1

    /** Whether the rain sound is the above variant: sound block above camera block + 1 and the camera column covered. */
    fun above(soundY: Int, cameraY: Int, cameraColumnHeight: Int) = soundY > cameraY + 1 && cameraColumnHeight > cameraY
}
