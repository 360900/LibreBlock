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

package org.libreblock.data.registries.particle.data

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.NetworkCodec
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

/** Readers of particle options, by particle type; types not listed have none. */
object ParticleDataFactories {
    private val COLOR = codec("color" to Codecs.INT)
    private val EFFECT = codec("color" to Codecs.INT, "power" to Codecs.FLOAT)
    private val GEYSER = codec("water_blocks" to Codecs.INT)
    private val GEYSER_BURST = codec("water_blocks" to Codecs.INT, "burst_impulse_base" to Codecs.FLOAT)

    private val FACTORIES: Map<ResourceLocation, ParticleDataFactory<*>> = mapOf(
        "block" to BlockParticleData, "block_marker" to BlockParticleData, "falling_dust" to BlockParticleData, "dust_pillar" to BlockParticleData, "block_crumble" to BlockParticleData,
        "dust" to DustParticleData,
        "dust_color_transition" to codec("from_color" to Codecs.INT, "to_color" to Codecs.INT, "scale" to Codecs.FLOAT),
        "entity_effect" to COLOR, "tinted_leaves" to COLOR, "flash" to COLOR,
        "effect" to EFFECT, "instant_effect" to EFFECT,
        "dragon_breath" to codec("power" to Codecs.FLOAT),
        "current_down" to codec("radius" to Codecs.FLOAT),
        "bubble_column_up" to codec("pop_chance" to Codecs.FLOAT),
        "geyser" to GEYSER, "geyser_plume" to GEYSER, "geyser_base" to GEYSER_BURST, "geyser_poof" to GEYSER_BURST,
        "sculk_charge" to SculkChargeParticleData,
        "item" to ItemParticleData,
        "vibration" to VibrationParticleData,
        "trail" to codec("target_x" to Codecs.DOUBLE, "target_y" to Codecs.DOUBLE, "target_z" to Codecs.DOUBLE, "color" to Codecs.INT, "duration" to Codecs.VAR_INT),
        "shriek" to ShriekParticleData,
    ).mapKeys { minecraft(it.key) }

    fun read(buffer: PlayInByteBuffer, type: ParticleType): ParticleData = FACTORIES[type.identifier]?.read(buffer, type) ?: ParticleData(type)

    private fun codec(vararg fields: Pair<String, NetworkCodec<*>>): ParticleDataFactory<CodecParticleData> {
        val codec = Codecs.record(*fields)
        return object : ParticleDataFactory<CodecParticleData> {
            override fun read(buffer: PlayInByteBuffer, type: ParticleType) = CodecParticleData(type, codec.read(buffer))
        }
    }
}
