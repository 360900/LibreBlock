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

import org.libreblock.util.json.Jackson
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * What Re-Create hands to world creation (spec ui/world-list statements 38 and 39). [gameMode] is `hardcore`, `survival`, `creative`
 * or null to keep the creation default; [dataPacks] is the temporary copy of the world's `datapacks` folder, null without one; [gameRules]
 * are the saved rules by id, empty when missing or unreadable. [generator] is the saved overworld generator compound (spec ui/world-create statement 85).
 */
data class WorldRecreation(
    val name: String,
    val allowCommands: Boolean,
    val difficulty: String,
    val gameMode: String?,
    val seed: String,
    val dataPacks: Path?,
    val features: List<String>,
    val gameRules: Map<String, Any> = emptyMap(),
    val generateStructures: Boolean = true,
    val bonusChest: Boolean = false,
    val generator: Map<*, *>? = null,
    val enabledPacks: List<String> = listOf("vanilla"),
    val disabledPacks: List<String> = emptyList(),
) {
    companion object {
        const val DATA_PACKS = "datapacks"
        const val TEMPORARY = "mcworld-"
        const val WORLD_GEN = "data/minecraft/world_gen_settings.dat"
        const val GAME_RULES = "data/minecraft/game_rules.dat"

        /** Statement 39: the creation game mode for a world of game type [type]. */
        fun gameMode(hardcore: Boolean, type: Int): String? = when {
            hardcore -> "hardcore"
            type == 0 || type == 2 -> "survival"
            type == 1 -> "creative"
            else -> null
        }

        /** The settings of a store world the server has not created yet, from its creation settings. */
        fun fresh(world: SingleplayerWorld): WorldRecreation {
            val creation = world.creation ?: CreationSettings()
            val generator = when (creation.levelType) {
                "minecraft:flat" -> mapOf("type" to "minecraft:flat", "settings" to runCatching { Jackson.MAPPER.readValue(creation.generatorSettings, Map::class.java) }.getOrNull())
                "minecraft:debug_all_block_states" -> mapOf("type" to "minecraft:debug")
                else -> mapOf("type" to "minecraft:noise")
            }
            val features = creation.enabledPacks.mapNotNull { if (it == "vanilla") "minecraft:vanilla" else if ('/' in it) null else "minecraft:$it" }
            return WorldRecreation(
                world.name, world.allowCommands, world.difficulty.lowercase(), gameMode(world.hardcore, WorldSummary.GAME_TYPES.indexOf(world.gameMode.lowercase())), world.seed, null, features,
                creation.gameRules, creation.generateStructures, creation.bonusChest, generator, creation.enabledPacks, creation.disabledPacks,
            )
        }

        /** The `data` compound of a saved data file of [save], empty when missing or unreadable. */
        private fun saved(save: Path, file: String): Map<*, *> = try {
            WorldFiles.read(save.resolve(file))["data"] as? Map<*, *> ?: emptyMap<Any, Any>()
        } catch (_: Exception) {
            emptyMap<Any, Any>()
        }

        /** Reads the settings of [save] fully, the seed from its world generation settings or else [seed]; [copyFailure] gets the source path when its data packs can not be carried over. */
        fun read(save: Path, seed: String, copyFailure: (Path) -> Unit): WorldRecreation {
            val data = WorldFiles.read(save.resolve(WorldFiles.LEVEL))["Data"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val summary = WorldFiles.parse(mapOf("Data" to data), WorldSummary(null, "", save, save))
            val settings = data["difficulty_settings"] as? Map<*, *>
            val worldGen = saved(save, WORLD_GEN)
            val packs = data["DataPacks"] as? Map<*, *>
            val difficulty = (settings?.get("difficulty") as? String)?.takeIf { it in listOf("peaceful", "easy", "normal", "hard") && settings["hardcore"] is Number && settings["locked"] is Number } ?: "normal"
            return WorldRecreation(
                name = data["LevelName"] as? String ?: "",
                allowCommands = summary.allowCommands,
                difficulty = difficulty,
                gameMode = gameMode(summary.hardcore, summary.gameType),
                seed = (worldGen["seed"] as? Number)?.toLong()?.toString() ?: seed,
                dataPacks = copyDataPacks(save.resolve(DATA_PACKS), copyFailure),
                features = (data["enabled_features"] as? List<*>).orEmpty().filterIsInstance<String>(),
                gameRules = saved(save, GAME_RULES).entries.mapNotNull { (key, value) -> if (key is String && value != null) key to value else null }.toMap(),
                generateStructures = flag(worldGen["generate_structures"], true),
                bonusChest = flag(worldGen["bonus_chest"], false),
                generator = ((worldGen["dimensions"] as? Map<*, *>)?.get("minecraft:overworld") as? Map<*, *>)?.get("generator") as? Map<*, *>,
                enabledPacks = (packs?.get("Enabled") as? List<*>)?.filterIsInstance<String>()?.ifEmpty { null } ?: listOf("vanilla"),
                disabledPacks = (packs?.get("Disabled") as? List<*>).orEmpty().filterIsInstance<String>(),
            )
        }

        private fun flag(value: Any?, default: Boolean) = when (value) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            else -> default
        }

        /** Statement 38: copies [source] into a new temporary folder; null when it is empty, missing or a copy fails (then [copyFailure] runs). */
        fun copyDataPacks(source: Path, copyFailure: (Path) -> Unit): Path? {
            var target: Path? = null
            try {
                if (!Files.isDirectory(source)) throw IOException("$source is missing")
                Files.walk(source).use { files ->
                    for (file in files) {
                        if (file == source) continue
                        val folder = target ?: Files.createTempDirectory(TEMPORARY).also { target = it }
                        val copy = folder.resolve(source.relativize(file).toString())
                        if (Files.isDirectory(file)) Files.createDirectories(copy) else Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING)
                    }
                }
                return target
            } catch (_: Exception) {
                target?.toFile()?.deleteRecursively()
                copyFailure(source)
                return null
            }
        }
    }
}
