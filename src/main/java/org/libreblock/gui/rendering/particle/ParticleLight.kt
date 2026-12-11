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

import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.SensorPhases
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.types.Particle
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Packed particle light of spec `rendering/particles`, rules 18, 19 and 143: block light × 16 in the low 16 bits, sky light × 16 in the high 16 bits. */
object ParticleLight {
    const val FULL_BRIGHT = 15728880
    const val FULL_SKY = 15728640

    fun pack(block: Int, sky: Int) = (sky shl 20) or (block shl 4)

    fun light(particle: Particle): Int {
        val position = particle.blockPosition
        val chunk = particle.session.world.chunks[position.chunkPosition] ?: return FULL_SKY
        val inChunk = position.inChunkPosition
        val level = chunk.light[inChunk]
        val state = chunk[inChunk]
        if (emissive(state)) return FULL_BRIGHT
        return pack(max(level.block, state?.luminance ?: 0), level.sky)
    }

    /** Whether the state renders emissive, spec `rendering/terrain` rule 47. */
    fun emissive(state: BlockState?): Boolean {
        val block = state?.block?.identifier ?: return false
        if (block == MinecraftBlocks.MAGMA_BLOCK) return true
        if (block != MinecraftBlocks.SCULK_SENSOR && block != CALIBRATED_SCULK_SENSOR) return false
        return state.properties[BlockProperties.SCULK_SENSOR_PHASE] == SensorPhases.ACTIVE
    }

    private val CALIBRATED_SCULK_SENSOR = minecraft("calibrated_sculk_sensor")

    fun smooth(light: Int, fraction: Float): Int {
        val block = min((light and 0xFFFF) + floor(fraction.coerceIn(0.0f, 1.0f) * 240.0f).toInt(), 240)
        return (light and 0xFFFF.inv()) or block
    }

    fun block15(light: Int) = (light and 0xFFFF.inv()) or 240

    /** The lightmap sample point of rule 142, as the particle vertex shader computes it. */
    fun sample(light: Int) = floatArrayOf(coordinate(light and 0xFFFF), coordinate(light ushr 16))

    private fun coordinate(value: Int) = (value / 255.0f + 1.0f / 32.0f).coerceIn(1.0f / 32.0f, 31.0f / 32.0f)

    /** Whether the fragment shader discards a fragment of a quad with the vertex alpha byte [alpha] over a texel with alpha [texel], rule 142. */
    fun discarded(alpha: Int, texel: Float) = alpha / 255.0f * texel < 0.1f
}
