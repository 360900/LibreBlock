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

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * What Re-Create hands to world creation (spec ui/world-list statements 38 and 39). [gameMode] is `hardcore`, `survival`, `creative`
 * or null to keep the creation default; [dataPacks] is the temporary copy of the world's `datapacks` folder, null without one; [gameRules]
 * are the saved rules by id, empty when missing or unreadable.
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
            val difficulty = (settings?.get("difficulty") as? String)?.takeIf { it in listOf("peaceful", "easy", "normal", "hard") && settings["hardcore"] is Number && settings["locked"] is Number } ?: "normal"
            return WorldRecreation(
                name = data["LevelName"] as? String ?: "",
                allowCommands = summary.allowCommands,
                difficulty = difficulty,
                gameMode = gameMode(summary.hardcore, summary.gameType),
                seed = (saved(save, WORLD_GEN)["seed"] as? Number)?.toLong()?.toString() ?: seed,
                dataPacks = copyDataPacks(save.resolve(DATA_PACKS), copyFailure),
                features = (data["enabled_features"] as? List<*>).orEmpty().filterIsInstance<String>(),
                gameRules = saved(save, GAME_RULES).entries.mapNotNull { (key, value) -> if (key is String && value != null) key to value else null }.toMap(),
            )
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
