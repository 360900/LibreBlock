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

import org.libreblock.commands.arguments.CommandRegistryView
import org.libreblock.commands.arguments.ParticleOptions
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.vibration.BlockSource
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.NetworkCodec
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

/** Readers of particle options, by particle type; types not listed have none. */
object ParticleDataFactories {
    private val COLOR = codec("color" to Codecs.INT)
    private val EFFECT = codec("color" to Codecs.INT, "power" to Codecs.FLOAT)
    private val GEYSER = codec("water_blocks" to Codecs.INT)
    private val GEYSER_BURST = codec("water_blocks" to Codecs.INT, "burst_impulse_base" to Codecs.FLOAT)

    /** The types with a required `block_state`. */
    val BLOCK_TYPES = setOf("block", "block_marker", "falling_dust", "dust_pillar", "block_crumble").mapTo(HashSet()) { minecraft(it) }

    private val FACTORIES: Map<ResourceLocation, ParticleDataFactory<*>> = mapOf(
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
    ).mapKeys { minecraft(it.key) } + BLOCK_TYPES.associateWith { BlockParticleData }

    fun read(buffer: PlayInByteBuffer, type: ParticleType): ParticleData = FACTORIES[type.identifier]?.read(buffer, type) ?: ParticleData(type)

    fun fromOptions(session: PlaySession, type: ParticleType, options: Map<String, Any?>): ParticleData {
        val data = try {
            when (FACTORIES[type.identifier]) {
                null -> null
                BlockParticleData -> BlockParticleData(BlockStateDataCodec.decode(session.registries, options["block_state"]), type)
                ItemParticleData -> ItemParticleData.fromTemplate(session, type, ComponentDataFormReader.template(options["item"], session.registries))
                else -> decodeOptions(type, options)
            }
        } catch (_: Exception) {
            null
        }
        return data ?: if (options.isEmpty()) type.default() else CodecParticleData(type, options)
    }

    private fun decodeOptions(type: ParticleType, options: Map<String, Any?>): ParticleData {
        val decoded = ParticleOptions.decode(type.identifier, options, CommandRegistryView.EMPTY)
        return when (type.identifier) {
            minecraft("dust") -> DustParticleData((decoded.getValue("color") as Int).rgb().rgba(), decoded.getValue("scale") as Float, type)
            minecraft("sculk_charge") -> SculkChargeParticleData(decoded.getValue("roll") as Float, type)
            minecraft("shriek") -> ShriekParticleData(decoded.getValue("delay") as Int, type)
            minecraft("trail") -> {
                val (x, y, z) = decoded.getValue("target") as List<*>
                CodecParticleData(type, mapOf("target_x" to x, "target_y" to y, "target_z" to z, "color" to decoded.getValue("color"), "duration" to decoded.getValue("duration")))
            }

            minecraft("vibration") -> {
                val (x, y, z) = decoded.getValue("destination") as ParticleOptions.BlockPositionSource
                VibrationParticleData(BlockSource(BlockPosition(x, y, z)), decoded.getValue("arrival_in_ticks") as Int, type)
            }

            else -> CodecParticleData(type, decoded)
        }
    }

    private fun codec(vararg fields: Pair<String, NetworkCodec<*>>): ParticleDataFactory<CodecParticleData> {
        val codec = Codecs.record(*fields)
        return object : ParticleDataFactory<CodecParticleData> {
            override fun read(buffer: PlayInByteBuffer, type: ParticleType) = CodecParticleData(type, codec.read(buffer))
        }
    }
}
