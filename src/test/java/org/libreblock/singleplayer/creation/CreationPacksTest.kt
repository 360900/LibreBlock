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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.pack.PackDetector
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackType
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec ui/world-create statements 52, 55 and 57 to 63, 77 and 79. */
class CreationPacksTest {
    private lateinit var root: Path
    private val default = WorldCreation.DEFAULT_CONFIGURATION

    @BeforeEach
    fun setup() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        root = Files.createTempDirectory("libreblock-creation-packs")
    }

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun packs() = CreationPacks(root, PackDetector(SymlinkAllowList(null)))

    private fun folderPack(name: String, vararg files: String) {
        val pack = Files.createDirectories(root.resolve(name))
        Files.writeString(pack.resolve("pack.mcmeta"), """{"pack": {"description": "test", "min_format": 129, "max_format": 129}}""")
        for (file in files) Files.createDirectories(pack.resolve(file).parent).also { Files.writeString(pack.resolve(file), "{}") }
    }

    /** The single biome pack earlier versions wrote into new worlds: the current data pack format and the preset with a fixed desert overworld. */
    private fun legacyBiomePack(datapacks: Path) {
        val pack = datapacks.resolve(CreationFiles.BIOME_PACK)
        val format = PackType.DATA.game.major
        val preset = Files.createDirectories(pack.resolve("data/minecraft/worldgen/world_preset")).resolve("single_biome_surface.json")
        Files.writeString(pack.resolve("pack.mcmeta"), Jackson.MAPPER.writeValueAsString(mapOf("pack" to mapOf("description" to "single biome world", "min_format" to format, "max_format" to format))))
        Files.writeString(preset, Jackson.MAPPER.writeValueAsString(mapOf("dimensions" to CreationFiles.singleBiome(minecraft("desert")))))
    }

    private fun noise(type: String, settings: String, source: Map<*, *>) =
        mapOf("type" to type, "generator" to mapOf("type" to "minecraft:noise", "settings" to settings, "biome_source" to source))

    private fun vanillaDimensions() = linkedMapOf(
        WorldCreation.OVERWORLD to noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:overworld")),
        WorldCreation.NETHER to noise("minecraft:the_nether", "minecraft:nether", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether")),
        WorldCreation.END to noise("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:the_end")),
    )

    @Test
    fun `the repository lists vanilla, the feature packs and folder packs`() {
        folderPack("biomes", "data/test/worldgen/biome/odd.json")
        val packs = packs()
        assertEquals(listOf("file/biomes", "minecart_improvements", "redstone_experiments", "trade_rebalance", "vanilla"), packs.ids)
        assertEquals(listOf("minecart_improvements", "redstone_experiments", "trade_rebalance"), packs.featurePacks.map { it.id })
        assertEquals(PackSource.WORLD, packs.repository["file/biomes"]!!.source)
        assertTrue(packs.repository["file/biomes"]!!.compatibility.compatible)
        assertEquals(setOf(minecraft("trade_rebalance")), packs.features("trade_rebalance"))
        assertEquals(setOf(minecraft("vanilla")), packs.features("vanilla"))
    }

    @Test
    fun `experiments switched on join in reverse listing order`() {
        val packs = packs()
        val enabled = packs.experiments(listOf("vanilla"), setOf("minecart_improvements", "trade_rebalance"))
        assertEquals(listOf("vanilla", "trade_rebalance", "minecart_improvements"), enabled)
        val selection = packs.select(enabled, default)
        assertEquals(listOf("redstone_experiments"), selection.disabled)
        assertFalse(packs.experimental(listOf("vanilla")))
        assertEquals(setOf(minecraft("vanilla"), minecraft("minecart_improvements"), minecraft("trade_rebalance")), packs.reload(selection).features)
    }

    @Test
    fun `an unchanged experiments screen keeps or reorders the selection`() {
        val packs = packs()
        assertEquals(listOf("vanilla", "trade_rebalance"), packs.experiments(listOf("vanilla", "trade_rebalance"), setOf("trade_rebalance")))
        assertEquals(listOf("vanilla", "trade_rebalance"), packs.experiments(listOf("trade_rebalance", "vanilla"), setOf("trade_rebalance")))
    }

    @Test
    fun `an experimental data pack selection asks first`() {
        assertTrue(packs().experimental(listOf("vanilla", "trade_rebalance")))
    }

    @Test
    fun `nothing selected reloads with vanilla`() {
        val packs = packs()
        val result = packs.reload(packs.select(emptyList(), default))
        assertEquals(listOf("vanilla"), result.enabled)
        assertEquals(listOf("minecart_improvements", "redstone_experiments", "trade_rebalance"), result.disabled)
        assertEquals(setOf(minecraft("vanilla")), result.features)
    }

    @Test
    fun `folder packs adding registry entries make the registries unstable`() {
        folderPack("biomes", "data/test/worldgen/biome/odd.json")
        folderPack("functions", "data/test/function/hello.mcfunction")
        val packs = packs()
        assertTrue(packs.unstable(listOf("vanilla", "file/biomes")))
        assertFalse(packs.unstable(listOf("vanilla", "file/functions")))
        assertFalse(packs.unstable(listOf("vanilla", "trade_rebalance")))
        legacyBiomePack(root)
        assertFalse(CreationPacks(root).unstable(listOf("vanilla", "file/libreblock_single_biome")))
        assertTrue(CreationPacks(root).unstable(listOf("vanilla", "file/libreblock_single_biome", "file/biomes")))
    }

    @Test
    fun `non-vanilla-like dimensions make the registries unstable`() {
        val packs = packs()
        val valid = vanillaDimensions()
        assertFalse(packs.unstable(listOf("vanilla"), valid))
        assertTrue(packs.unstable(listOf("vanilla"), valid - WorldCreation.END))
        assertTrue(packs.unstable(listOf("vanilla", "trade_rebalance"), valid - WorldCreation.NETHER))
    }

    @Test
    fun `data pack dimensions override the selected dimensions`() {
        folderPack("dims", "data/test/dimension/custom.json", "data/test/worldgen/dimension/other.json")
        Files.writeString(root.resolve("dims/data/test/dimension/custom.json"), """{"type":"test:type","generator":{"type":"minecraft:noise"}}""")
        val packs = packs()
        val dimensions = packs.dimensions(listOf("vanilla", "file/dims"))
        assertEquals(setOf("test:custom"), dimensions.keys)
        assertEquals("test:type", dimensions["test:custom"]!!["type"])
        assertTrue(packs.valid(listOf("vanilla", "file/dims")))
    }

    private fun tag(pack: String, name: String, content: String) {
        val file = root.resolve("$pack/data/minecraft/tags/worldgen/world_preset/$name.json")
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    @Test
    fun `the world types follow the tags of the enabled packs`() {
        val odd = ResourceLocation("test", "odd")
        val even = ResourceLocation("test", "even")
        folderPack("presets", "data/test/worldgen/world_preset/odd.json", "data/test/worldgen/world_preset/even.json")
        folderPack("tags")
        val packs = packs()
        fun types(vararg enabled: String) = packs.worldTypes(enabled.toList())
        assertEquals(WorldCreation.Types.DEFAULT, types("vanilla", "trade_rebalance"))
        assertEquals(WorldCreation.Types.DEFAULT, types("vanilla", "file/presets"))
        assertEquals(WorldCreation.Types(emptyList(), emptyList()), types("trade_rebalance"))
        assertEquals(WorldCreation.Types(listOf(even, odd), listOf(even, odd)), types("file/presets"))
        tag("presets", "normal", """{"values": ["test:odd", {"id": "test:missing", "required": false}]}""")
        assertEquals(WorldCreation.Types(WorldCreation.DEFAULT_TYPES + odd, WorldCreation.DEFAULT_TYPES + odd + WorldCreation.DEBUG), types("vanilla", "file/presets"))
        assertEquals(WorldCreation.Types(listOf(odd), listOf(odd)), types("file/presets"))
        tag("tags", "normal", """{"replace": true, "values": ["test:even"]}""")
        assertEquals(WorldCreation.Types(listOf(even), listOf(even, WorldCreation.DEBUG)), types("vanilla", "file/presets", "file/tags"))
        tag("tags", "normal", """{"replace": true, "values": []}""")
        assertEquals(WorldCreation.ALTERNATE_TYPES + even + odd, types("vanilla", "file/presets", "file/tags").normal)
        tag("tags", "normal", """{"values": ["test:missing"]}""")
        assertEquals(WorldCreation.ALTERNATE_TYPES, types("vanilla", "file/tags").normal)
        tag("tags", "normal", """{"values": ["#minecraft:extended"]}""")
        assertEquals(WorldCreation.ALTERNATE_TYPES, types("vanilla", "file/tags").normal)
        tag("tags", "normal", "{")
        assertEquals(WorldCreation.Types.DEFAULT, types("vanilla", "file/tags"))
    }

    @Test
    fun `the biomes are those of the enabled packs`() {
        folderPack("biomes", "data/test/worldgen/biome/cave/odd.json", "data/test/tags/worldgen/biome/tag.json")
        val packs = packs()
        assertEquals(FlatSettings.biomes, packs.biomes(listOf("vanilla")))
        assertEquals(FlatSettings.biomes + ResourceLocation("test", "cave/odd"), packs.biomes(listOf("vanilla", "file/biomes")))
        assertEquals(listOf(ResourceLocation("test", "cave/odd")), packs.biomes(listOf("file/biomes")))
    }

    @Test
    fun `packs that do not load fail the validation`() {
        folderPack("biomes", "data/test/worldgen/biome/odd.json", "data/test/dimension_type/odd.json")
        folderPack("broken", "data/test/worldgen/biome/odd.json")
        Files.writeString(root.resolve("broken/data/test/worldgen/biome/odd.json"), "{")
        folderPack("dimension", "data/test/dimension/odd.json")
        folderPack("preset", "data/test/worldgen/world_preset/odd.json", "data/test/worldgen/biome/odd.json")
        val packs = packs()
        val odd = ResourceLocation("test", "odd")
        assertTrue(packs.valid(listOf("vanilla", "trade_rebalance", "file/biomes"), odd))
        assertFalse(packs.valid(listOf("vanilla", "file/broken")))
        assertTrue(packs.valid(listOf("vanilla", "file/broken", "file/biomes")))
        assertFalse(packs.valid(listOf("vanilla", "file/dimension")))
        Files.writeString(root.resolve("dimension/data/test/dimension/odd.json"), """{"type": "test:odd", "generator": {"type": "minecraft:noise"}}""")
        assertTrue(packs.valid(listOf("vanilla", "file/dimension")))
        assertFalse(packs.valid(listOf("vanilla"), odd))
        assertFalse(packs.valid(listOf("trade_rebalance")))
        assertFalse(packs.valid(listOf("file/biomes")))
        assertTrue(packs.valid(listOf("file/preset")))
    }

    @Test
    fun `the pack copy keeps the legacy single biome pack compatible`() {
        folderPack("functions", "data/test/function/hello.mcfunction")
        legacyBiomePack(root)
        val target = Files.createTempDirectory("libreblock-creation-copy")
        try {
            CreationFiles.copy(root, target)
            assertTrue(Files.isRegularFile(target.resolve("functions/data/test/function/hello.mcfunction")))
            val preset = Jackson.MAPPER.readValue(Files.readString(target.resolve("libreblock_single_biome/data/minecraft/worldgen/world_preset/single_biome_surface.json")), Map::class.java)
            val overworld = (preset["dimensions"] as Map<*, *>)["minecraft:overworld"] as Map<*, *>
            assertEquals(mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert"), (overworld["generator"] as Map<*, *>)["biome_source"])
            val copied = CreationPacks(target, PackDetector(SymlinkAllowList(null)))
            assertTrue(copied.repository["file/libreblock_single_biome"]!!.compatibility.compatible)
            assertFalse(copied.unstable(listOf("vanilla", "file/libreblock_single_biome")))
        } finally {
            target.toFile().deleteRecursively()
        }
    }

    private fun write(file: String, content: String) = root.resolve(file).let { Files.createDirectories(it.parent); Files.writeString(it, content) }

    @Test
    fun `a missing pack leaves the selection`() {
        val packs = packs()
        val selection = packs.select(packs.experiments(listOf("vanilla", "file/gone"), emptySet()), default)
        assertEquals(listOf("vanilla"), selection.enabled)
        assertEquals(default.disabled, selection.disabled)
    }

    @Test
    fun `the superflat presets follow the visible tag of the enabled packs`() {
        folderPack("flat")
        write("flat/data/test/worldgen/flat_level_generator_preset/odd.json", """{"display": "minecraft:stone", "settings": {"layers": [{"block": "minecraft:stone", "height": 2}], "biome": "minecraft:desert", "lakes": true, "structure_overrides": "test:towers"}}""")
        val packs = packs()
        assertEquals(FlatSettings.PRESETS.map { it.id }, packs.flatPresets(listOf("vanilla", "file/flat")).map { it.id })
        write("flat/data/minecraft/tags/worldgen/flat_level_generator_preset/visible.json", """{"values": ["test:odd"]}""")
        assertEquals(FlatSettings.PRESETS.map { it.id }, packs.flatPresets(listOf("vanilla")).map { it.id })
        val presets = packs.flatPresets(listOf("vanilla", "file/flat"))
        assertEquals(FlatSettings.PRESETS.map { it.id } + ResourceLocation("test", "odd"), presets.map { it.id })
        val odd = presets.last()
        assertEquals("flat_world_preset.test.odd", odd.key)
        assertEquals(minecraft("stone"), odd.display)
        assertEquals("2*minecraft:stone;minecraft:desert", odd.settings.write())
        assertEquals(listOf("test:towers"), odd.settings.structureSets)
        assertTrue(odd.settings.lakes)
    }

    @Test
    fun `a pack replaces the settings of the flat world preset`() {
        folderPack("flat")
        write("flat/data/minecraft/worldgen/world_preset/flat.json", """{"dimensions": {"minecraft:overworld": {"type": "minecraft:overworld", "generator": {"type": "minecraft:flat", "settings": {"layers": [{"block": "minecraft:stone", "height": 5}], "biome": "minecraft:desert"}}}}}""")
        val packs = packs()
        assertEquals(FlatSettings.default().write(), packs.flat(listOf("vanilla")).write())
        assertEquals("5*minecraft:stone;minecraft:desert", packs.flat(listOf("vanilla", "file/flat")).write())
    }

    @Test
    fun `structure sets of removed packs fail the validation`() {
        folderPack("sets", "data/test/worldgen/structure_set/towers.json", "data/test/tags/worldgen/structure_set/all.json")
        val packs = packs()
        for (sets in listOf(listOf("test:towers"), listOf("#test:all"))) {
            assertTrue(packs.valid(listOf("vanilla", "file/sets"), FlatSettings.PLAINS, sets))
            assertFalse(packs.valid(listOf("vanilla"), FlatSettings.PLAINS, sets))
        }
        assertTrue(packs.valid(listOf("vanilla"), FlatSettings.PLAINS, listOf("villages", "minecraft:strongholds")))
    }
}
