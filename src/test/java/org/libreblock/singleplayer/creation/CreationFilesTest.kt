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

package org.libreblock.singleplayer.creation

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.data.language.OwnFileError
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.CreationSettings
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldSummary
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.util.json.Jackson
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.GZIPOutputStream
import kotlin.io.path.div
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** The level files written before the first start of a world the server properties cannot express (spec protocol/server-management, spec other/gaps-12). */
class CreationFilesTest {
    private val root = Files.createTempDirectory("libreblock-creation-files").toRealPath()
    private val outside = Files.createDirectories(root / "outside")
    private val directory = root / "Desert"
    private val save = directory / "world"
    private val level get() = save / WorldFiles.LEVEL
    private val settings get() = save / WorldGenSettings.FILE

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private val desert = CreationFiles.singleBiome(minecraft("desert"))

    private fun world(
        dimensions: Map<String, Map<*, *>> = desert,
        seed: String = "-5",
        name: String = "Desert",
        enabledPacks: List<String> = listOf("vanilla"),
        features: List<String> = emptyList(),
    ) = SingleplayerWorld(
        name = name, seed = seed, gameMode = "Creative", difficulty = "Hard", hardcore = true, allowCommands = true,
        creation = CreationSettings("minecraft:single_biome_surface", generateStructures = false, bonusChest = true, enabledPacks = enabledPacks, dimensions = dimensions, features = features),
    )

    private fun data() = WorldFiles.read(level)["Data"] as Map<*, *>

    private fun generation() = assertIs<WorldGenSettings.Result.Valid>(WorldGenSettings.read(save)).settings

    private fun write(file: Path, data: Map<String, Any>) {
        Files.createDirectories(file.parent)
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to data), false, true)
        GZIPOutputStream(Files.newOutputStream(file)).use { it.write(buffer.toArray()) }
    }

    private fun staged() = Files.walk(save).use { files -> files.filter { it.fileName.toString().endsWith(".staged") }.toList() }

    @Test
    fun `level data written before the first start reads back as the created world`() {
        assertTrue(CreationFiles.level(save, world()))
        val data = data()
        assertEquals(listOf(WorldSummary.DATA_VERSION, WorldSummary.STORAGE_CURRENT, 0.toByte(), 0.toByte()), listOf(data["DataVersion"], data["version"], data["initialized"], data["allowCommands"]))
        assertFalse("enabled_features" in data)
        assertEquals(LevelData(name = "Desert", gameType = "creative", difficulty = "hard", hardcore = true, allowCommands = false), LevelData.read(level))
        assertEquals(WorldGenSettings(-5L, generateStructures = false, bonusChest = true, dimensions = desert), generation())
        assertFalse(WorldFiles.initialized(save))
        assertTrue(staged().isEmpty())
        val recreation = WorldRecreation.read(save) {}
        assertEquals("-5", recreation.seed)
        assertEquals(desert, recreation.dimensions)
    }

    @Test
    fun `features of folder packs reach the level data`() {
        CreationFiles.level(save, world(enabledPacks = listOf("vanilla", "file/rebalance"), features = listOf("minecraft:vanilla", "minecraft:trade_rebalance")))
        assertEquals(listOf("minecraft:vanilla", "minecraft:trade_rebalance"), data()["enabled_features"])
        assertEquals(mapOf("Enabled" to listOf("vanilla", "file/rebalance"), "Disabled" to emptyList<String>()), data()["DataPacks"])
    }

    @Test
    fun `stored seed text is parsed like the seed box`() {
        CreationFiles.level(save, world(seed = "desert"))
        assertEquals(WorldSeed.parse("desert"), generation().seed)
        assertEquals("desert".hashCode().toLong(), generation().seed)
    }

    @Test
    fun `booleans of the dimensions are written as bytes`() {
        val dimensions = mapOf("minecraft:overworld" to mapOf("type" to "minecraft:overworld", "generator" to mapOf("type" to "custom:generator", "lakes" to true)))
        CreationFiles.level(save, world(dimensions = dimensions))
        val generator = ((WorldFiles.read(settings)["data"] as Map<*, *>)["dimensions"] as Map<*, *>).let { (it["minecraft:overworld"] as Map<*, *>)["generator"] as Map<*, *> }
        assertEquals(1.toByte(), generator["lakes"])
    }

    @Test
    fun `dimension tag types and features survive a profile reload`() {
        val generator = linkedMapOf<String, Any>(
            "type" to "custom:generator", "byte" to 3.toByte(), "short" to 4.toShort(), "int" to 5, "long" to 6L, "float" to 0.5f, "double" to 0.25,
            "bytes" to byteArrayOf(1, 2), "ints" to intArrayOf(3, 4), "longs" to longArrayOf(5L, 6L), "layers" to listOf(mapOf("height" to 1.toShort())), "flag" to true,
        )
        val dimensions = linkedMapOf<String, Map<*, *>>(WorldCreation.OVERWORLD to mapOf("type" to "minecraft:overworld", "generator" to generator), "test:extra" to mapOf("type" to "test:extra", "generator" to mapOf("type" to "test:void")))
        val stored = world(dimensions = dimensions, features = listOf("minecraft:vanilla", "test:feature"))
        val reloaded = Jackson.MAPPER.readValue(Jackson.MAPPER.writeValueAsString(stored), SingleplayerWorld::class.java)
        assertEquals(listOf("minecraft:vanilla", "test:feature"), reloaded.creation!!.features)
        assertEquals(listOf(WorldCreation.OVERWORLD, "test:extra"), reloaded.creation!!.dimensions.keys.toList())
        CreationFiles.level(save, reloaded)
        val written = (generation().dimensions[WorldCreation.OVERWORLD]!!["generator"]) as Map<*, *>
        assertEquals(listOf(3.toByte(), 4.toShort(), 5, 6L, 0.5f, 0.25, 1.toByte()), listOf("byte", "short", "int", "long", "float", "double", "flag").map { written[it] })
        assertContentEquals(byteArrayOf(1, 2), written["bytes"] as ByteArray)
        assertContentEquals(intArrayOf(3, 4), written["ints"] as IntArray)
        assertContentEquals(longArrayOf(5L, 6L), written["longs"] as LongArray)
        assertEquals(listOf(mapOf("height" to 1.toShort())), written["layers"])
        assertEquals(listOf("minecraft:vanilla", "test:feature"), data()["enabled_features"])
    }

    @Test
    fun `dimensions of older profiles read as plain objects`() {
        val json = """{"name":"Old","creation":{"levelType":"minecraft:single_biome_surface","dimensions":{"minecraft:overworld":{"type":"minecraft:overworld","generator":{"type":"minecraft:noise","settings":"minecraft:overworld","biome_source":{"type":"minecraft:fixed","biome":"minecraft:desert"}}}}}}"""
        val world = Jackson.MAPPER.readValue(json, SingleplayerWorld::class.java)
        assertEquals(desert[WorldCreation.OVERWORLD], world.creation!!.dimensions[WorldCreation.OVERWORLD])
        assertEquals(emptyList(), world.creation!!.features)
    }

    @Test
    fun `a save holding a world is left alone`() {
        write(level, mapOf("LevelName" to "Kept", "initialized" to 1.toByte()))
        val before = Files.readAllBytes(level)
        assertFalse(CreationFiles.level(save, world()))
        assertContentEquals(before, Files.readAllBytes(level))
        assertFalse(Files.exists(settings))

        Files.delete(level)
        Files.writeString(level, "not level data")
        assertFalse(CreationFiles.level(save, world()))
        assertEquals("not level data", Files.readString(level))
        assertFalse(Files.exists(settings))
    }

    @Test
    fun `a file in place of a folder is named`() {
        Files.createDirectories(save)
        val data = Files.writeString(save.resolve("data"), "a file")
        assertEquals("$data is not a folder", assertFailsWith<OwnFileError> { CreationFiles.level(save, world()) }.message)
    }

    @Test
    fun `a save with only the backup level file is preserved`() {
        val old = save / WorldFiles.LEVEL_OLD
        write(old, mapOf("LevelName" to "Backup", "initialized" to 1.toByte()))
        val before = Files.readAllBytes(old)
        assertTrue(WorldFiles.initialized(save))
        assertFalse(CreationFiles.level(save, world()))
        assertFalse(Files.exists(level))
        assertFalse(Files.exists(settings))
        assertContentEquals(before, Files.readAllBytes(old))
    }

    @Test
    fun `levels without the initialized key or of an older save count as worlds`() {
        assertFalse(WorldFiles.initialized(save))
        write(level, mapOf("LevelName" to "Old"))
        assertTrue(WorldFiles.initialized(save))
        write(level, mapOf("initialized" to 0.toByte()))
        assertFalse(WorldFiles.initialized(save))
        write(save / WorldFiles.LEVEL_OLD, mapOf("initialized" to 0.toByte()))
        assertFalse(WorldFiles.initialized(save))
        write(save / WorldFiles.LEVEL_OLD, mapOf("initialized" to 1.toByte()))
        assertTrue(WorldFiles.initialized(save))
    }

    @Test
    fun `a linked level file and its target stay untouched`() {
        val target = Files.writeString(outside / "level.dat", "elsewhere")
        Files.createDirectories(save)
        Files.createSymbolicLink(level, target)
        assertTrue(WorldFiles.initialized(save))
        assertFalse(CreationFiles.level(save, world()))
        assertTrue(Files.isSymbolicLink(level))
        assertEquals("elsewhere", Files.readString(target))
        assertFalse(Files.exists(settings))
    }

    @Test
    fun `linked folders are refused before anything is written`() {
        Files.createDirectories(save)
        Files.createSymbolicLink(save / "data", outside)
        assertFailsWith<IOException> { CreationFiles.level(save, world()) }
        assertFalse(Files.exists(level))
        assertEquals(0, Files.list(outside).use { it.count() })

        Files.delete(save / "data")
        Files.createDirectories(save / "data")
        Files.createSymbolicLink(save / "data/minecraft", outside)
        assertFailsWith<IOException> { CreationFiles.level(save, world()) }
        assertFalse(Files.exists(level))
        assertEquals(0, Files.list(outside).use { it.count() })
    }

    @Test
    fun `a linked save or world folder is refused before locking`() {
        Files.createDirectories(directory)
        Files.createSymbolicLink(save, outside)
        assertFailsWith<IOException> { CreationFiles.level(save, world()) }
        assertEquals(0, Files.list(outside).use { it.count() })

        val linked = Files.createSymbolicLink(root / "Linked", outside)
        assertFailsWith<IOException> { CreationFiles.level(linked / "world", world()) }
        assertEquals(0, Files.list(outside).use { it.count() })
    }

    @Test
    fun `linked published or staged files are replaced without touching their targets`() {
        val settingsTarget = Files.writeString(outside / "settings", "settings elsewhere")
        val stagedTarget = Files.writeString(outside / "staged", "staged elsewhere")
        Files.createDirectories(settings.parent)
        Files.createSymbolicLink(settings, settingsTarget)
        Files.createSymbolicLink(save / "level.dat.staged", stagedTarget)
        assertTrue(CreationFiles.level(save, world()))
        assertFalse(Files.isSymbolicLink(settings))
        assertEquals(desert, generation().dimensions)
        assertEquals("settings elsewhere", Files.readString(settingsTarget))
        assertEquals("staged elsewhere", Files.readString(stagedTarget))
        assertTrue(staged().isEmpty())
    }

    @Test
    fun `an interrupted publication is written again cleanly`() {
        Files.createDirectories(settings.parent)
        Files.writeString(settings, "half written")
        Files.writeString(save / "level.dat.staged", "half staged")
        Files.writeString(settings.resolveSibling(settings.fileName.toString() + ".staged"), "half staged")
        assertFalse(WorldFiles.initialized(save))
        assertTrue(CreationFiles.level(save, world()))
        assertEquals(desert, generation().dimensions)
        assertEquals("Desert", data()["LevelName"])
        assertTrue(staged().isEmpty())

        assertTrue(CreationFiles.level(save, world(name = "Renamed", seed = "7")))
        assertEquals("Renamed", data()["LevelName"])
        assertEquals(7L, generation().seed)
    }

    @Test
    fun `fresh store worlds show their experimental features`() {
        val world = world(features = listOf("minecraft:vanilla", "minecraft:trade_rebalance"))
        CreationFiles.level(save, world)
        val summary = assertNotNull(WorldFiles.summary(world, "Desert", directory, save, SymlinkAllowList.NONE))
        assertTrue(summary.fresh)
        assertTrue(summary.experimental)
        assertTrue(summary.info().any { it.key == "selectWorld.experimental" })
    }

    @Test
    fun `a world whose level data waits for the server is listed and re-created as fresh`() {
        val world = world().also { it.created = Instant.fromEpochMilliseconds(1_000_000L) }
        CreationFiles.level(save, world)
        val summary = assertNotNull(WorldFiles.summary(world, "Desert", directory, save, SymlinkAllowList.NONE))
        assertTrue(summary.fresh)
        assertEquals(1_000_000L, summary.lastPlayed)
        assertEquals(WorldSummary.DATA_VERSION, summary.dataVersion)
        assertTrue(summary.compatible)
        assertEquals(null, summary.backupStatus.suffix)
        val played = WorldSummary(null, "Played", root, root).copy(lastPlayed = 2_000_000L)
        assertEquals(listOf("Played", "Desert"), listOf(summary, played).sortedWith(WorldSummary.ORDER).map { it.folder })

        Files.createDirectories(save / WorldRecreation.DATA_PACKS / "biomes")
        Files.writeString(save / WorldRecreation.DATA_PACKS / "biomes/pack.mcmeta", "{}")
        val pending = world.copy(creation = world.creation!!.copy(enabledPacks = listOf("vanilla", "file/biomes"), gameRules = mapOf("minecraft:keep_inventory" to true)))
        val recreation = WorldRecreation.fresh(pending, save) { throw AssertionError(it) }
        try {
            assertTrue(Files.isRegularFile(recreation.dataPacks!! / "biomes/pack.mcmeta"))
            assertEquals(mapOf("minecraft:keep_inventory" to true), recreation.gameRules)
            assertEquals(listOf("vanilla", "file/biomes"), recreation.enabledPacks)
        } finally {
            recreation.dataPacks?.toFile()?.deleteRecursively()
        }

        write(level, mapOf("LevelName" to "Desert", "initialized" to 1.toByte(), "version" to WorldSummary.STORAGE_CURRENT))
        assertFalse(assertNotNull(WorldFiles.summary(world, "Desert", directory, save, SymlinkAllowList.NONE)).fresh)
    }
}
