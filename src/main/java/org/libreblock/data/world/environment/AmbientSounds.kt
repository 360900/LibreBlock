/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import org.libreblock.data.registries.identified.ResourceLocation

typealias AmbientMood = AmbientSounds.Mood
typealias AmbientAddition = AmbientSounds.Addition

/** The `minecraft:audio/ambient_sounds` attribute: biome loop, mood and additions (sound/engine 8.3 and 8.4). */
data class AmbientSounds(
    val loop: ResourceLocation? = null,
    val mood: Mood? = null,
    val additions: List<Addition> = emptyList(),
) {
    data class Mood(val sound: ResourceLocation, val delay: Int = 6000, val extent: Int = 8, val offset: Double = 2.0)

    data class Addition(val sound: ResourceLocation, val chance: Double)

    companion object {
        val NONE = AmbientSounds()
        val EMPTY = NONE

        /** A sound event holder: a registry id or an inline `{sound_id, range}` object. */
        private fun sound(value: Any?): ResourceLocation? = when (value) {
            is String -> ResourceLocation.of(value)
            is ResourceLocation -> value
            is Map<*, *> -> sound(value["sound_id"] ?: value["id"])
            else -> null
        }

        private fun Any?.number() = (this as? Number) ?: this?.toString()?.toDoubleOrNull()

        fun parse(value: Any?): AmbientSounds? {
            if (value !is Map<*, *>) return null
            val mood = (value["mood"] as? Map<*, *>)?.let { mood ->
                Mood(sound(mood["sound"]) ?: return@let null, mood["tick_delay"].number()?.toInt() ?: 6000, mood["block_search_extent"].number()?.toInt() ?: 8, mood["offset"].number()?.toDouble() ?: 2.0)
            }
            val additions = when (val additions = value["additions"]) {
                is List<*> -> additions
                null -> emptyList()
                else -> listOf(additions)
            }.mapNotNull { addition -> (addition as? Map<*, *>)?.let { Addition(sound(it["sound"]) ?: return@let null, it["tick_chance"].number()?.toDouble() ?: return@let null) } }
            return AmbientSounds(sound(value["loop"]), mood, additions)
        }
    }
}
