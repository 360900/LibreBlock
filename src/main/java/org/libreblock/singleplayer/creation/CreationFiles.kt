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

package org.libreblock.singleplayer.creation

import org.libreblock.config.KeptFiles
import org.libreblock.data.language.OwnFileError
import org.libreblock.data.language.OwnText
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.CreationSettings
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.WorldLock
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldSummary
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.zip.GZIPOutputStream

/** The files world creation writes into the new world's folder (spec ui/world-create). */
object CreationFiles {
    /** The single biome data pack earlier versions wrote into new worlds; Re-Create still accepts it. */
    const val BIOME_PACK = "libreblock_single_biome"
    private const val STAGED = ".staged"

    /** Copies the temporary pack folder into the world's `datapacks` folder, folders before their content. */
    fun copy(source: Path, target: Path) {
        Files.walk(source).use { files ->
            for (file in files) {
                val copy = target.resolve(source.relativize(file).toString())
                if (Files.isDirectory(file)) Files.createDirectories(copy) else Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun noise(type: String, settings: String, source: Map<String, Any>) = mapOf("type" to type, "generator" to mapOf("type" to "minecraft:noise", "settings" to settings, "biome_source" to source))

    private val NETHER = noise("minecraft:the_nether", "minecraft:nether", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether"))
    private val END = noise("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:the_end"))

    val normal = mapOf(
        WorldCreation.OVERWORLD to noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:overworld")),
        WorldCreation.NETHER to NETHER,
        WorldCreation.END to END,
    )

    /** The dimensions of `minecraft:single_biome_surface` with [biome] as the overworld's fixed biome. */
    fun singleBiome(biome: ResourceLocation): Map<String, Map<*, *>> = linkedMapOf(
        WorldCreation.OVERWORLD to noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:fixed", "biome" to biome.toString())),
        WorldCreation.NETHER to NETHER,
        WorldCreation.END to END,
    )

    /** Whether the flat world properties create [dimensions]: an overworld of the default type next to the default nether and end, nothing else. */
    fun flatDefault(dimensions: Map<String, Map<*, *>>): Boolean {
        if (dimensions.keys != setOf(WorldCreation.OVERWORLD, WorldCreation.NETHER, WorldCreation.END)) return false
        val overworld = dimensions[WorldCreation.OVERWORLD]!!
        if (overworld.keys != setOf("type", "generator") || overworld["type"] != "minecraft:overworld") return false
        return dimensions[WorldCreation.NETHER] == NETHER && dimensions[WorldCreation.END] == END
    }

    /**
     * Writes the level data and world generation settings of [world] into [save] before the server's first start, for dimensions its
     * properties cannot express (spec protocol/server-management; spec other/gaps-12); the server then sets the world up itself.
     * The save and the folders on the way must be real folders, not links. Under the save's `session.lock`, which is released again before
     * returning, a save holding a world is left alone (false). Both files are staged first, then the generation settings and last `level.dat`
     * are moved into place, so an interrupted write leaves no `level.dat` and the next start writes both again.
     */
    fun level(save: Path, world: SingleplayerWorld): Boolean {
        val creation = world.creation ?: return false
        folder(save.parent)
        folder(save)
        WorldLock.acquireSession(save).use {
            if (WorldFiles.initialized(save)) return false
            val settings = generationFile(save)
            val level = save.resolve(WorldFiles.LEVEL)
            if (Files.isDirectory(settings, NOFOLLOW_LINKS)) throw OwnFileError(OwnText("singleplayer.error.file.folder", settings.toString()))
            val stagedSettings = stage(settings, mapOf("DataVersion" to WorldSummary.DATA_VERSION, "data" to settings(world, creation)))
            val stagedLevel = stage(level, mapOf("Data" to data(world, creation)))
            Files.move(stagedSettings, settings, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            Files.move(stagedLevel, level, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
        return true
    }

    fun newTerrainSettings(save: Path, seed: Long, dimensions: Map<String, Map<*, *>>) {
        val data = mapOf("seed" to seed, "generate_structures" to byte(true), "bonus_chest" to byte(false), "dimensions" to tags(dimensions))
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { it.write(encode(mapOf("DataVersion" to WorldSummary.DATA_VERSION, "data" to data))) }
        replaceTerrainSettings(save, bytes.toByteArray())
    }

    fun replaceTerrainSettings(save: Path, settings: ByteArray) {
        val file = generationFile(save)
        val staged = KeptFiles.temporary(file)
        try {
            KeptFiles.write(staged, settings, file.takeIf(Files::exists), sync = true)
            Files.move(staged, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(staged)
        }
    }

    private fun generationFile(save: Path): Path {
        val file = save.resolve(WorldGenSettings.FILE)
        var parent = save
        for (name in save.relativize(file.parent)) {
            parent = parent.resolve(name)
            folder(parent)
        }
        return file
    }

    /** [path] is a real folder, created when missing; a link or a file there is refused. */
    private fun folder(path: Path) {
        if (Files.isSymbolicLink(path)) throw OwnFileError(OwnText("singleplayer.error.folder.link", path.toString()))
        if (!Files.exists(path, NOFOLLOW_LINKS)) Files.createDirectory(path)
        if (!Files.isDirectory(path, NOFOLLOW_LINKS)) throw OwnFileError(OwnText("singleplayer.error.folder.file", path.toString()))
    }

    /** Writes [root] gzip-compressed next to [target] under a fixed name, replacing what an earlier interrupted write left there. */
    private fun stage(target: Path, root: Map<String, Any>): Path {
        val staged = target.resolveSibling(target.fileName.toString() + STAGED)
        Files.deleteIfExists(staged)
        GZIPOutputStream(Files.newOutputStream(staged, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, NOFOLLOW_LINKS)).use { it.write(encode(root)) }
        return staged
    }

    private fun encode(root: Map<String, Any>) = OutByteBuffer().apply { writeNBT(root, false, true) }.toArray()

    /** `level.dat` → `Data`: commands are recorded as not allowed, like in a world the server creates; the operator file grants them. */
    private fun data(world: SingleplayerWorld, creation: CreationSettings): Map<String, Any> {
        val data = linkedMapOf<String, Any>(
            "DataVersion" to WorldSummary.DATA_VERSION,
            "version" to WorldSummary.STORAGE_CURRENT,
            "LevelName" to world.name,
            "GameType" to WorldSummary.GAME_TYPES.indexOf(world.gameMode.lowercase()).coerceAtLeast(0),
            "allowCommands" to byte(false),
            "initialized" to byte(false),
            "difficulty_settings" to mapOf("difficulty" to world.difficulty.lowercase(), "hardcore" to byte(world.hardcore), "locked" to byte(false)),
            "DataPacks" to mapOf("Enabled" to creation.enabledPacks, "Disabled" to creation.disabledPacks),
        )
        val features = WorldRecreation.features(world)
        if (features != listOf(WorldRecreation.VANILLA_FEATURE)) data["enabled_features"] = features
        return data
    }

    private fun settings(world: SingleplayerWorld, creation: CreationSettings) = mapOf(
        "seed" to WorldSeed.parse(world.seed),
        "generate_structures" to byte(creation.generateStructures),
        "bonus_chest" to byte(creation.bonusChest),
        "dimensions" to tags(creation.dimensions),
    )

    private fun byte(value: Boolean): Byte = if (value) 1 else 0

    /** [value] as tag values: booleans become bytes, everything else stays. */
    fun tags(value: Any?): Any? = when (value) {
        is Boolean -> byte(value)
        is Map<*, *> -> value.entries.associate { (key, entry) -> key.toString() to tags(entry) }
        is List<*> -> value.map(::tags)
        else -> value
    }
}
