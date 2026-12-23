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

package org.libreblock.singleplayer

import org.libreblock.singleplayer.creation.CreationPacks
import java.nio.file.Path

/** The world generation settings of a 26.4 world, `data/minecraft/world_gen_settings.dat` (spec other/gaps-12 statement 14). */
data class WorldGenSettings(
    val seed: Long,
    val generateStructures: Boolean = true,
    val bonusChest: Boolean = false,
    val legacyCustomOptions: String? = null,
    val dimensions: Map<String, Map<*, *>> = emptyMap(),
) {
    val overworld get() = dimensions[OVERWORLD]

    sealed interface Result {
        /** Missing, not gzip-compressed NBT, or failing to parse. */
        data object Unreadable : Result

        /** Parsed, but its dimensions lack the overworld: the read aborts (statement 17.2 and 17.3). */
        data class NoOverworld(val settings: WorldGenSettings) : Result

        data class Valid(val settings: WorldGenSettings) : Result
    }

    companion object {
        const val FILE = "data/minecraft/world_gen_settings.dat"
        const val OVERWORLD = "minecraft:overworld"

        /** Statement 17.2: gzip only, no size quota; a missing `data` reads as an empty compound, which fails the parse. */
        fun read(save: Path): Result {
            val root = try {
                WorldFiles.read(save.resolve(FILE), Int.MAX_VALUE)
            } catch (_: Exception) {
                return Result.Unreadable
            }
            val settings = parse(root["data"] as? Map<*, *> ?: emptyMap<Any, Any>()) ?: return Result.Unreadable
            return if (settings.overworld == null) Result.NoOverworld(settings) else Result.Valid(settings)
        }

        /** The `data` compound of statement 14, null when it fails to parse. */
        fun parse(data: Map<*, *>): WorldGenSettings? {
            val seed = data["seed"] as? Number ?: return null
            val legacy = data["legacy_custom_options"]
            if (legacy != null && legacy !is String) return null
            val dimensions = dimensions(data["dimensions"]) ?: return null
            return WorldGenSettings(seed.toLong(), flag(data["generate_structures"], true), flag(data["bonus_chest"], false), legacy as String?, dimensions)
        }

        /** Dimensions by id, each with a type (an id or inline) and a generator; null when one fails to parse. */
        fun dimensions(data: Any?): Map<String, Map<*, *>>? {
            val parsed: MutableMap<String, Map<*, *>> = linkedMapOf()
            for ((key, value) in data as? Map<*, *> ?: return null) {
                val id = (key as? String)?.let(::id) ?: return null
                if (value !is Map<*, *>) return null
                val type = value["type"]
                if (type !is String && type !is Map<*, *> || value["generator"] !is Map<*, *>) return null
                parsed[id] = value
            }
            return parsed
        }

        /**
         * Whether the dimensions of [settings] (null for the fresh fallback) with those of the [enabled] packs in [save]'s `datapacks` folder
         * overriding them, or those packs' registry entries, are not stable; opening such a world asks first.
         */
        fun experimental(save: Path, settings: WorldGenSettings?, enabled: List<String>): Boolean {
            val packs = CreationPacks(save.resolve(WorldRecreation.DATA_PACKS))
            val dimensions = settings?.dimensions.orEmpty() + packs.dimensions(enabled)
            return packs.unstable(enabled, dimensions.ifEmpty { null })
        }

        private fun flag(value: Any?, default: Boolean) = (value as? Number)?.let { it.toInt() != 0 } ?: default

        private fun id(text: String): String? {
            val colon = text.indexOf(':')
            val namespace = if (colon < 0) "minecraft" else text.substring(0, colon)
            val path = text.substring(colon + 1)
            if (!namespace.all { it in 'a'..'z' || it in '0'..'9' || it in "_-." } || !path.all { it in 'a'..'z' || it in '0'..'9' || it in "_-./" }) return null
            return "$namespace:$path"
        }
    }
}
