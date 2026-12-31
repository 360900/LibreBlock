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
 * [customized] is set when the world carries legacy customized-world options.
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
    val customized: Boolean = false,
    val dimensions: Map<String, Map<*, *>> = emptyMap(),
) {
    companion object {
        const val DATA_PACKS = "datapacks"
        const val TEMPORARY = "mcworld-"
        const val VANILLA_FEATURE = "minecraft:vanilla"
        const val GAME_RULES = "data/minecraft/game_rules.dat"

        /** Statement 39: the creation game mode for a world of game type [type]. */
        fun gameMode(hardcore: Boolean, type: Int): String? = when {
            hardcore -> "hardcore"
            type == 0 || type == 2 -> "survival"
            type == 1 -> "creative"
            else -> null
        }

        /**
         * The settings of a store world the server has not created yet, from its creation settings, with a copy of the `datapacks` folder
         * creation already wrote into [save] when there is one.
         */
        fun fresh(world: SingleplayerWorld, save: Path, copyFailure: (Path) -> Unit): WorldRecreation {
            val packs = save.resolve(DATA_PACKS).takeIf { Files.isDirectory(it) }?.let { copyDataPacks(it, copyFailure) }
            return fresh(world).copy(dataPacks = packs)
        }

        /** The enabled features of [world]'s creation settings, or the vanilla feature for older profiles without them. */
        fun features(world: SingleplayerWorld): List<String> = features(world.creation ?: CreationSettings())

        private fun features(creation: CreationSettings): List<String> = creation.features.ifEmpty {
            creation.enabledPacks.mapNotNull { if (it == "vanilla") "minecraft:vanilla" else if ('/' in it) null else "minecraft:$it" }
        }

        /** The settings of a store world the server has not created yet, from its creation settings. */
        fun fresh(world: SingleplayerWorld): WorldRecreation {
            val creation = world.creation ?: CreationSettings()
            val generator = (creation.dimensions["minecraft:overworld"]?.get("generator") as? Map<*, *>) ?: when (creation.levelType) {
                "minecraft:flat" -> mapOf("type" to "minecraft:flat", "settings" to runCatching { Jackson.MAPPER.readValue(creation.generatorSettings, Map::class.java) }.getOrNull())
                "minecraft:debug_all_block_states" -> mapOf("type" to "minecraft:debug")
                else -> mapOf("type" to "minecraft:noise")
            }
            return WorldRecreation(
                world.name, world.allowCommands, world.difficulty.lowercase(), gameMode(world.hardcore, WorldSummary.GAME_TYPES.indexOf(world.gameMode.lowercase())), world.seed, null, features(creation),
                creation.gameRules, creation.generateStructures, creation.bonusChest, generator, creation.enabledPacks, creation.disabledPacks, dimensions = creation.dimensions,
            )
        }

        /**
         * The `data` compound of `game_rules.dat`, gzip only with no size quota. A missing, unreadable or invalid file prefills no rules: one entry whose key is not
         * a string or whose value is neither a byte (boolean rule) nor an int invalidates the whole file. With [plain] an uncompressed file counts as well, as for the server.
         */
        fun gameRules(save: Path, plain: Boolean = false): Map<String, Any> = try {
            val data = WorldFiles.read(save.resolve(GAME_RULES), Int.MAX_VALUE, plain = plain)["data"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val rules = LinkedHashMap<String, Any>(data.size)
            for ((key, value) in data) {
                if (key !is String || (value !is Byte && value !is Int)) return emptyMap()
                rules[key] = value
            }
            rules
        } catch (_: Exception) {
            emptyMap()
        }

        /**
         * Reads the settings of [save] fully: `level.dat`, then the world generation settings, whose absence, failure or missing overworld
         * throws (spec other/gaps-12 statement 17.3), then the game rules; [copyFailure] gets the source path when its data packs can not be carried over.
         */
        fun read(save: Path, copyFailure: (Path) -> Unit): WorldRecreation {
            val data = WorldFiles.read(save.resolve(WorldFiles.LEVEL))["Data"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val summary = WorldFiles.parse(mapOf("Data" to data), WorldSummary(null, "", save, save))
            val settings = data["difficulty_settings"] as? Map<*, *>
            val worldGen = (WorldGenSettings.read(save) as? WorldGenSettings.Result.Valid)?.settings ?: throw IOException("$save has no valid world generation settings")
            val packs = data["DataPacks"] as? Map<*, *>
            val difficulty = (settings?.get("difficulty") as? String)?.takeIf { it in listOf("peaceful", "easy", "normal", "hard") && settings["hardcore"] is Number && settings["locked"] is Number } ?: "normal"
            return WorldRecreation(
                name = data["LevelName"] as? String ?: "",
                allowCommands = summary.allowCommands,
                difficulty = difficulty,
                gameMode = gameMode(summary.hardcore, summary.gameType),
                seed = worldGen.seed.toString(),
                dataPacks = copyDataPacks(save.resolve(DATA_PACKS), copyFailure),
                features = (data["enabled_features"] as? List<*>)?.filterIsInstance<String>() ?: listOf(VANILLA_FEATURE),
                gameRules = gameRules(save),
                generateStructures = worldGen.generateStructures,
                bonusChest = worldGen.bonusChest,
                generator = worldGen.overworld?.get("generator") as? Map<*, *>,
                enabledPacks = summary.dataPacks,
                disabledPacks = (packs?.get("Disabled") as? List<*>).orEmpty().filterIsInstance<String>(),
                customized = worldGen.legacyCustomOptions != null,
                dimensions = worldGen.dimensions,
            )
        }

        /** Copies [source] into a new temporary folder; null when it is empty, missing or a copy fails (then [copyFailure] runs and the folder stays). */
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
                copyFailure(source)
                return null
            }
        }
    }
}
