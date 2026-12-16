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
import org.libreblock.data.registries.sound.SoundEvents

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
            is ResourceLocation -> value
            is String -> runCatching { ResourceLocation.of(SoundEvents.identifier(value)) }.getOrNull()
            is Map<*, *> -> sound(value["sound_id"] ?: value["sound_name"] ?: value["id"])
            else -> null
        }

        private fun Map<*, *>.number(key: String, default: Double): Double? = if (key !in this) default else (this[key] as? Number)?.toDouble()

        fun parse(value: Any?): AmbientSounds? {
            if (value !is Map<*, *>) return null
            val loop = if ("loop" in value) sound(value["loop"]) ?: return null else null
            val mood = if ("mood" in value) {
                val map = value["mood"] as? Map<*, *> ?: return null
                val delay = map.number("tick_delay", 6000.0)?.toInt() ?: return null
                val extent = map.number("block_search_extent", 8.0)?.toInt() ?: return null
                val offset = map.number("offset", 2.0) ?: return null
                Mood(sound(map["sound"]) ?: return null, delay, extent, offset)
            } else null
            val rawAdditions = value["additions"]
            val additions = when (rawAdditions) {
                null -> emptyList()
                is List<*> -> rawAdditions
                is Map<*, *> -> listOf(rawAdditions)
                else -> return null
            }.map { addition ->
                val map = addition as? Map<*, *> ?: return null
                Addition(sound(map["sound"]) ?: return null, (map["tick_chance"] as? Number)?.toDouble() ?: return null)
            }
            return AmbientSounds(loop, mood, additions)
        }
    }
}
