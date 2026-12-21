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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.io.IOException
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import kotlin.io.path.div
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Where a 26.4 world keeps its settings, spec other/gaps-12 Part 2. */
class WorldGenSettingsTest {
    private val root = Files.createTempDirectory("libreblock-world-gen").toRealPath()
    private val save = Files.createDirectories(root / "world")

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun nbt(root: Map<String, Any>) = OutByteBuffer().apply { writeNBT(root, false, true) }.toArray()

    private fun write(file: String, root: Map<String, Any>, gzip: Boolean = true) {
        val path = save.resolve(file)
        Files.createDirectories(path.parent)
        if (gzip) GZIPOutputStream(Files.newOutputStream(path)).use { it.write(nbt(root)) } else Files.write(path, nbt(root))
    }

    /** A `level.dat` as 26.4 writes it for a vanilla world: no settings, seed, rules or `enabled_features`. */
    private fun level(extra: Map<String, Any> = emptyMap()) = write(WorldFiles.LEVEL, mapOf("Data" to mapOf(
        "version" to 19133, "DataVersion" to 5136, "LevelName" to "Gen", "GameType" to 0,
        "DataPacks" to mapOf("Enabled" to listOf("vanilla"), "Disabled" to emptyList<String>()),
    ) + extra))

    private fun dimension(type: Any = "minecraft:overworld") = mapOf("type" to type, "generator" to mapOf("type" to "minecraft:noise"))

    private val vanilla = mapOf("minecraft:overworld" to dimension(), "minecraft:the_nether" to dimension("minecraft:the_nether"), "minecraft:the_end" to dimension("minecraft:the_end"))

    private fun worldGen(data: Map<String, Any>, gzip: Boolean = true) = write(WorldGenSettings.FILE, mapOf("DataVersion" to 5136, "data" to data), gzip)

    private fun gameRules(data: Map<String, Any>) = write(WorldRecreation.GAME_RULES, mapOf("DataVersion" to 5136, "data" to data))

    private fun recreate() = WorldRecreation.read(save) {}.also { it.dataPacks?.toFile()?.deleteRecursively() }

    @Test
    fun `a vanilla world is not experimental and defaults to the vanilla feature`() {
        level()
        val summary = assertNotNull(WorldFiles.summary(null, "world", root, save, SymlinkAllowList.NONE))
        assertEquals(WorldSummary.Kind.NORMAL, summary.kind)
        assertFalse(summary.experimental)
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla))
        assertEquals(listOf("minecraft:vanilla"), recreate().features)
    }

    @Test
    fun `enabled features with trade rebalance are experimental`() {
        level(mapOf("enabled_features" to listOf("minecraft:vanilla", "minecraft:trade_rebalance")))
        assertTrue(assertNotNull(WorldFiles.summary(null, "world", root, save, SymlinkAllowList.NONE)).experimental)
    }

    @Test
    fun `re-create prefills the world generation settings`() {
        level()
        worldGen(mapOf("seed" to 12345L, "generate_structures" to 0.toByte(), "bonus_chest" to 1.toByte(), "dimensions" to vanilla))
        val recreation = recreate()
        assertEquals("12345", recreation.seed)
        assertFalse(recreation.generateStructures)
        assertTrue(recreation.bonusChest)
        assertFalse(recreation.customized)
        assertEquals(mapOf("type" to "minecraft:noise"), recreation.generator)
        assertEquals(vanilla, recreation.dimensions)
    }

    @Test
    fun `re-create prefills the saved game rules`() {
        level()
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla))
        gameRules(mapOf("minecraft:keep_inventory" to 1.toByte(), "minecraft:max_entity_cramming" to 100000))
        assertEquals(mapOf<String, Any>("minecraft:keep_inventory" to 1.toByte(), "minecraft:max_entity_cramming" to 100000), recreate().gameRules)
    }

    @Test
    fun `re-create without game rules prefills none`() {
        level()
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla))
        assertEquals(emptyMap(), recreate().gameRules)
        write(WorldRecreation.GAME_RULES, mapOf("data" to mapOf("minecraft:keep_inventory" to 1.toByte())), gzip = false)
        assertEquals(emptyMap(), recreate().gameRules)
    }

    @Test
    fun `one invalid game rule entry prefills no game rules`() {
        level()
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla))
        gameRules(mapOf("minecraft:keep_inventory" to 1.toByte(), "minecraft:max_entity_cramming" to "many"))
        assertEquals(emptyMap(), recreate().gameRules)
        gameRules(mapOf("minecraft:keep_inventory" to 1.toByte(), "minecraft:spawn_radius" to 10L))
        assertEquals(emptyMap(), recreate().gameRules)
        gameRules(mapOf("minecraft:keep_inventory" to 1.toByte(), "minecraft:fall_damage" to mapOf("value" to 1.toByte())))
        assertEquals(emptyMap(), recreate().gameRules)
        gameRules(mapOf("minecraft:keep_inventory" to 1.toByte()))
        assertEquals(mapOf<String, Any>("minecraft:keep_inventory" to 1.toByte()), recreate().gameRules)
    }

    @Test
    fun `re-create fails without valid world generation settings`() {
        level()
        assertFailsWith<IOException> { recreate() }
        worldGen(mapOf("seed" to 1L, "dimensions" to mapOf("minecraft:the_nether" to dimension("minecraft:the_nether"))))
        assertFailsWith<IOException> { recreate() }
        worldGen(mapOf("seed" to 1L, "dimensions" to emptyMap<String, Any>()))
        assertFailsWith<IOException> { recreate() }
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla), gzip = false)
        assertFailsWith<IOException> { recreate() }
    }

    @Test
    fun `re-create marks legacy customized options`() {
        level()
        worldGen(mapOf("seed" to 1L, "legacy_custom_options" to "x", "dimensions" to vanilla))
        assertTrue(recreate().customized)
    }

    @Test
    fun `missing, uncompressed and unparsable files are unreadable`() {
        assertEquals(WorldGenSettings.Result.Unreadable, WorldGenSettings.read(save))
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla), gzip = false)
        assertEquals(WorldGenSettings.Result.Unreadable, WorldGenSettings.read(save))
        worldGen(mapOf("seed" to 1L, "dimensions" to mapOf("minecraft:overworld" to mapOf("type" to 5, "generator" to mapOf("type" to "minecraft:noise")))))
        assertEquals(WorldGenSettings.Result.Unreadable, WorldGenSettings.read(save))
        write(WorldGenSettings.FILE, mapOf("DataVersion" to 5136))
        assertEquals(WorldGenSettings.Result.Unreadable, WorldGenSettings.read(save))
        worldGen(mapOf("dimensions" to vanilla))
        assertEquals(WorldGenSettings.Result.Unreadable, WorldGenSettings.read(save))
    }

    @Test
    fun `a parsed file without the overworld aborts`() {
        worldGen(mapOf("seed" to 1L, "dimensions" to mapOf("minecraft:the_nether" to dimension("minecraft:the_nether"))))
        assertEquals(1L, assertIs<WorldGenSettings.Result.NoOverworld>(WorldGenSettings.read(save)).settings.seed)
        worldGen(mapOf("seed" to 1L, "dimensions" to emptyMap<String, Any>()))
        assertIs<WorldGenSettings.Result.NoOverworld>(WorldGenSettings.read(save))
    }

    private fun vanillaDimension(type: String, settings: String, source: Map<String, Any>) = mapOf("type" to type, "generator" to mapOf("type" to "minecraft:noise", "settings" to settings, "biome_source" to source))

    private val stable = mapOf(
        "minecraft:overworld" to vanillaDimension("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:overworld")),
        "minecraft:the_nether" to vanillaDimension("minecraft:the_nether", "minecraft:nether", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether")),
        "minecraft:the_end" to vanillaDimension("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:the_end")),
    )

    private fun pack(name: String, file: String, json: String) {
        val path = save.resolve("datapacks/$name/$file")
        Files.createDirectories(path.parent)
        Files.writeString(path, json)
    }

    @Test
    fun `only a missing DataPacks key defaults to the vanilla pack`() {
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla))
        level(mapOf("DataPacks" to mapOf("Enabled" to emptyList<String>(), "Disabled" to listOf("vanilla"))))
        assertEquals(emptyList(), assertNotNull(WorldFiles.summary(null, "world", root, save, SymlinkAllowList.NONE)).dataPacks)
        assertEquals(emptyList(), recreate().enabledPacks)
        write(WorldFiles.LEVEL, mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to "Gen", "GameType" to 0)))
        assertEquals(listOf("vanilla"), assertNotNull(WorldFiles.summary(null, "world", root, save, SymlinkAllowList.NONE)).dataPacks)
        assertEquals(listOf("vanilla"), recreate().enabledPacks)
    }

    @Test
    fun `an enabled list holding no string defaults to the vanilla pack`() {
        worldGen(mapOf("seed" to 1L, "dimensions" to vanilla))
        level(mapOf("DataPacks" to mapOf("Enabled" to listOf(1, 2), "Disabled" to emptyList<String>())))
        assertEquals(listOf("vanilla"), assertNotNull(WorldFiles.summary(null, "world", root, save, SymlinkAllowList.NONE)).dataPacks)
        assertEquals(listOf("vanilla"), recreate().enabledPacks)
    }

    @Test
    fun `the open prompt judges the dimensions and data pack registries, not the enabled features`() {
        level(mapOf("enabled_features" to listOf("minecraft:vanilla", "minecraft:trade_rebalance"), "DataPacks" to mapOf("Enabled" to listOf("vanilla", "file/extra"), "Disabled" to emptyList<String>())))
        val summary = assertNotNull(WorldFiles.summary(null, "world", root, save, SymlinkAllowList.NONE))
        assertEquals(listOf("vanilla", "file/extra"), summary.dataPacks)
        val settings = WorldGenSettings(1L, dimensions = stable)
        assertFalse(WorldGenSettings.experimental(save, settings, summary.dataPacks))
        assertFalse(WorldGenSettings.experimental(save, null, summary.dataPacks))
        assertTrue(WorldGenSettings.experimental(save, settings.copy(dimensions = stable + ("foo:bar" to dimension())), summary.dataPacks))
        assertTrue(WorldGenSettings.experimental(save, settings.copy(dimensions = stable + ("minecraft:the_end" to dimension("minecraft:overworld"))), summary.dataPacks))
        pack("other", "data/foo/worldgen/biome/a.json", "{}")
        assertFalse(WorldGenSettings.experimental(save, settings, summary.dataPacks))
        pack("extra", "data/foo/worldgen/biome/a.json", "{}")
        assertTrue(WorldGenSettings.experimental(save, settings, summary.dataPacks))
        assertTrue(WorldGenSettings.experimental(save, null, summary.dataPacks))
        assertFalse(WorldGenSettings.experimental(save, settings, listOf("vanilla")))
    }

    @Test
    fun `a valid file with defaults and legacy options`() {
        worldGen(mapOf("seed" to 1L, "legacy_custom_options" to "x", "dimensions" to mapOf("minecraft:overworld" to dimension(mapOf("height" to 384)))))
        val settings = assertIs<WorldGenSettings.Result.Valid>(WorldGenSettings.read(save)).settings
        assertEquals(WorldGenSettings(1L, true, false, "x", mapOf("minecraft:overworld" to dimension(mapOf("height" to 384)))), settings)
    }
}
