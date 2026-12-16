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

package org.libreblock.data.registries.sound

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries

/** An entry of the synchronized `minecraft:block_sound_set` registry and the sounds it plays (data/synced-registries, 5.16). */
data class BlockSoundSet(
    val volume: Float = 1.0f,
    val pitch: Float = 1.0f,
    val breakSound: ResourceLocation? = null,
    val stepSound: ResourceLocation? = null,
    val placeSound: ResourceLocation? = null,
    val hitSound: ResourceLocation? = null,
    val fallSound: ResourceLocation? = null,
) {
    fun place() = placeSound?.let { BlockSound(it, (volume + 1.0f) / 2.0f, pitch * 0.8f) }
    fun destroy() = breakSound?.let { BlockSound(it, (volume + 1.0f) / 2.0f, pitch * 0.8f) }
    fun hit() = hitSound?.let { BlockSound(it, (volume + 1.0f) / 8.0f, pitch * 0.5f) }
    fun step() = stepSound?.let { BlockSound(it, volume * 0.15f, pitch) }
    fun mutedStep() = stepSound?.let { BlockSound(it, volume * 0.05f, pitch * 0.8f) }
    fun fall() = fallSound?.let { BlockSound(it, volume * 0.5f, pitch * 0.75f) }

    data class BlockSound(val sound: ResourceLocation, val volume: Float, val pitch: Float)

    companion object {
        /** The set of a block whose sound set is not in the registry: silent. */
        val EMPTY = BlockSoundSet()
        private val REGISTRY = minecraft("block_sound_set")

        /** The set [id] names in the synchronized registry, or [EMPTY] when the registry has no such entry. */
        fun of(registries: Registries, id: ResourceLocation?) = of(id?.let { registries.syncedData[REGISTRY]?.get(it) } as? Map<*, *>)

        /** The set of [state]: the sound set id its block gives for it (block/properties, Sound sets) in the synchronized registry. */
        fun of(registries: Registries, state: BlockState): BlockSoundSet {
            val manager = state.block.states as? PropertyStateManager
            val names = manager?.let { state.properties.entries.associate { (property, value) -> property.name to it.name(property, value) } } ?: emptyMap()
            return of(registries, state.block.base.sound[names])
        }

        fun of(data: Map<*, *>?): BlockSoundSet {
            if (data == null) return EMPTY
            fun sound(key: String) = when (val value = data[key]) {
                null -> null
                is Map<*, *> -> (value["sound_id"] as? String ?: value["sound_name"] as? String)?.let { ResourceLocation.of(SoundEvents.identifier(it)) }
                is String -> ResourceLocation.of(SoundEvents.identifier(value))
                else -> null
            }
            return BlockSoundSet(
                volume = (data["volume"] as Number?)?.toFloat() ?: 1.0f,
                pitch = (data["pitch"] as Number?)?.toFloat() ?: 1.0f,
                breakSound = sound("break_sound"),
                stepSound = sound("step_sound"),
                placeSound = sound("place_sound"),
                hitSound = sound("hit_sound"),
                fallSound = sound("fall_sound"),
            )
        }
    }
}
