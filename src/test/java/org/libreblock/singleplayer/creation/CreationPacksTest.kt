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
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackResourcesOpener
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStack
import org.libreblock.assets.pack.PackType
import org.libreblock.assets.pack.StackedPack
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

    @Test
    fun `unreadable dimensions do not hide other dimensions from a recreated world`() {
        folderPack("dims")
        write("dims/data/test/dimension/unreadable.json", "{")
        val type = dimensionType(attributes = """{"minecraft:gameplay/bed_rule": {}}""")
        write("dims/data/test/dimension/custom.json", """{"type": $type, "generator": {"type": "test:generator"}}""")
        val packs = packs()
        val enabled = listOf("vanilla", "file/dims")
        assertFalse(packs.valid(enabled))
        val dimensions = packs.dimensions(enabled)
        assertEquals(setOf("test:custom"), dimensions.keys)
        assertEquals(Jackson.STRICT.readValue(type, Map::class.java), dimensions.getValue("test:custom")["type"])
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
        folderPack("biomes")
        biome("biomes/data/test/worldgen/biome/odd.json")
        write("biomes/data/test/dimension_type/odd.json", dimensionType())
        folderPack("broken", "data/test/worldgen/biome/odd.json")
        Files.writeString(root.resolve("broken/data/test/worldgen/biome/odd.json"), "{")
        folderPack("dimension", "data/test/dimension/odd.json")
        folderPack("preset")
        write("preset/data/test/worldgen/world_preset/odd.json", WORLD_PRESET)
        val packs = packs()
        val odd = ResourceLocation("test", "odd")
        assertTrue(packs.valid(listOf("vanilla", "trade_rebalance", "file/biomes"), odd))
        assertFalse(packs.valid(listOf("vanilla", "file/broken")))
        folderPack("notes", "data/test/notes.json")
        Files.writeString(root.resolve("notes/data/test/notes.json"), "{")
        assertTrue(packs().valid(listOf("vanilla", "file/notes")))
        for (directory in listOf("recipe", "advancement", "loot_table", "worldgen/feature", "trade_set")) {
            folderPack("unreadable")
            write("unreadable/data/test/$directory/odd.json", "{")
            assertFalse(packs().valid(listOf("vanilla", "file/unreadable")), directory)
            root.resolve("unreadable").toFile().deleteRecursively()
        }
        assertTrue(packs.valid(listOf("vanilla", "file/broken", "file/biomes")))
        assertFalse(packs.valid(listOf("vanilla", "file/dimension")))
        Files.writeString(root.resolve("dimension/data/test/dimension/odd.json"), """{"type": "test:odd", "generator": {"type": "minecraft:noise"}}""")
        assertTrue(packs.valid(listOf("vanilla", "file/dimension")))
        assertFalse(packs.valid(listOf("vanilla", "file/gone")))
        assertFalse(packs.valid(listOf("vanilla"), odd))
        assertFalse(packs.valid(listOf("trade_rebalance")))
        assertFalse(packs.valid(listOf("file/biomes")))
        assertFalse(packs.valid(listOf("file/preset")))
        biome("preset/data/test/worldgen/biome/odd.json")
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

    private fun biome(file: String) = write(file, """{"has_precipitation": true, "temperature": 0.8, "downfall": 0.4, "effects": {"water_color": 4159204}}""")

    private fun dimensionType(spawnLight: String = "0", attributes: String = "{}") =
        """
        {
            "has_skylight": true,
            "has_ceiling": false,
            "has_ender_dragon_fight": false,
            "ambient_light": 0.0,
            "coordinate_scale": 1.0,
            "min_y": 0,
            "height": 256,
            "logical_height": 256,
            "infiniburn": "#minecraft:infiniburn_overworld",
            "monster_spawn_light_level": $spawnLight,
            "monster_spawn_block_light_limit": 0,
            "attributes": $attributes
        }
        """.trimIndent()

    companion object {
        private const val WORLD_PRESET = """{"dimensions": {"minecraft:overworld": {"type": "minecraft:overworld", "generator": {"type": "minecraft:noise"}}}}"""
    }

    private var checks = 0

    /** Whether vanilla with a pack of [files] below `data/` passes. */
    private fun passes(vararg files: Pair<String, String>): Boolean {
        val name = "check${checks++}"
        folderPack(name)
        for ((file, content) in files) write("$name/data/$file", content)
        return packs().valid(listOf("vanilla", "file/$name")).also { root.resolve(name).toFile().deleteRecursively() }
    }

    @Test
    fun `registry entry schemas are left to the server`() {
        folderPack("good")
        biome("good/data/test/worldgen/biome/odd.json")
        write("good/data/test/dimension_type/odd.json", dimensionType())
        write("good/data/test/worldgen/world_preset/odd.json", WORLD_PRESET)
        write("good/data/test/worldgen/flat_level_generator_preset/odd.json", """{"display": "minecraft:stone", "settings": {"layers": [{"block": "minecraft:stone", "height": 1}], "biome": "minecraft:plains"}}""")
        folderPack("bad-biome")
        write("bad-biome/data/test/worldgen/biome/bad.json", "{}")
        folderPack("bad-type")
        write("bad-type/data/test/dimension_type/bad.json", "{}")
        folderPack("bad-preset")
        write("bad-preset/data/test/worldgen/world_preset/bad.json", "{}")
        folderPack("bad-flat")
        write("bad-flat/data/test/worldgen/flat_level_generator_preset/bad.json", "{}")
        folderPack("bad-dialog")
        write("bad-dialog/data/test/dialog/bad.json", """{"type": "minecraft:notice"}""")
        folderPack("bad-dispense")
        write("bad-dispense/data/test/dispense_behavior/bad.json", """{"type": "minecraft:drop_item"}""")
        val packs = packs()
        assertTrue(packs.valid(listOf("file/good")))
        for (bad in listOf("bad-biome", "bad-type", "bad-preset", "bad-flat", "bad-dialog", "bad-dispense")) {
            assertTrue(packs.valid(listOf("file/good", "file/$bad")), bad)
        }
    }

    @Test
    fun `dimension type edits with object bed rules or unknown int providers pass validation`() {
        folderPack("bed-rules")
        write("bed-rules/data/minecraft/dimension_type/overworld.json", dimensionType(attributes = """{"minecraft:gameplay/bed_rule": {}}"""))
        folderPack("int-providers")
        write("int-providers/data/minecraft/dimension_type/overworld.json", dimensionType(spawnLight = """{"type": "test:light_level", "level": 7}"""))
        val packs = packs()
        assertTrue(packs.valid(listOf("vanilla", "file/bed-rules")))
        assertTrue(packs.valid(listOf("vanilla", "file/int-providers")))
    }

    @Test
    fun `valid list entries and unsynced worldgen entries pass validation`() {
        folderPack("good")
        biome("good/data/test/worldgen/biome/odd.json")
        write("good/data/test/dispense_behavior/odd.json", """[{"type": "minecraft:drop_item"}]""")
        write("good/data/test/block_transformer/odd.json", """[{"block_state_provider": {"type": "minecraft:rule_based", "rules": []}}]""")
        write("good/data/test/worldgen/feature/odd.json", """["not", "an", "object"]""")
        val packs = packs()
        assertTrue(packs.valid(listOf("vanilla", "file/good")))
    }

    @Test
    fun `an inline dimension type is experimental`() {
        val dimensions = vanillaDimensions()
        dimensions[WorldCreation.OVERWORLD] = dimensions.getValue(WorldCreation.OVERWORLD) + ("type" to Jackson.STRICT.readValue(dimensionType(), Map::class.java))
        assertTrue(packs().unstable(listOf("vanilla"), dimensions))
    }

    @Test
    fun `only the topmost file of an entry is read`() {
        folderPack("low")
        write("low/data/test/recipe/odd.json", "{")
        folderPack("high")
        write("high/data/test/recipe/odd.json", "{}")
        folderPack("filter")
        write("filter/pack.mcmeta", """{"pack": {"description": "test", "min_format": 129, "max_format": 129}, "filter": {"block": [{"namespace": "test", "path": "recipe/"}]}}""")
        val packs = packs()
        assertFalse(packs.valid(listOf("vanilla", "file/low")))
        assertTrue(packs.valid(listOf("vanilla", "file/low", "file/high")))
        assertFalse(packs.valid(listOf("vanilla", "file/high", "file/low")))
        assertTrue(packs.valid(listOf("vanilla", "file/low", "file/filter")))
    }

    @Test
    fun `broken and incomplete tags are left to the server`() {
        assertTrue(passes("test/tags/block/a.json" to "{"))
        assertTrue(passes("test/tags/worldgen/biome/a.json" to """{"values": ["minecraft:foo"]}"""))
        assertTrue(passes("test/tags/block/a.json" to """{"values": ["#test:b"]}"""))
    }

    @Test
    fun `tag files of several packs merge, those of an overlay replace the root's`() {
        val meta = """{"pack": {"description": "test", "min_format": 129, "max_format": 129}, "overlays": {"entries": [{"directory": "first", "min_format": 129, "max_format": 129}, {"directory": "second", "min_format": [129, 0], "max_format": 200}, {"directory": "old", "min_format": 100, "max_format": 128}]}}"""
        folderPack("base")
        write("base/data/test/tags/block/a.json", """{"values": ["minecraft:dirt"]}""")
        folderPack("overlaid")
        write("overlaid/pack.mcmeta", meta)
        fun file(directory: String, content: String) = write("overlaid/${directory}data/test/tags/block/a.json", content)
        file("", """{"values": ["minecraft:stone"]}""")
        fun tag(): List<String>? {
            val metadata = listOf("base", "overlaid").map { root.resolve(it) }.map { it to PackSources.readMetadata(it, PackType.DATA)!! }
            val stack = PackStack(metadata.map { (file, metadata) -> StackedPack(PackResourcesOpener.open(file, metadata), metadata.filter) })
            return DataPacks(stack, true).tags("block")[ResourceLocation("test", "a")]?.map { it.id.path }
        }
        assertEquals(listOf("dirt", "stone"), tag())
        file("old/", """{"values": ["minecraft:gravel"]}""")
        assertEquals(listOf("dirt", "stone"), tag())
        file("first/", """{"values": ["minecraft:sand"]}""")
        assertEquals(listOf("dirt", "sand"), tag())
        file("second/", """{"values": ["minecraft:clay"]}""")
        assertEquals(listOf("dirt", "clay"), tag())
        file("second/", "{")
        assertEquals(listOf("dirt"), tag())
        file("second/", """{"replace": true, "values": ["minecraft:clay"]}""")
        assertEquals(listOf("clay"), tag())
    }

    @Test
    fun `overlays of the old form need formats up to version 81`() {
        fun metadata(entry: String) = PackMetadata.read("""{"pack": {"description": "test", "min_format": 129, "max_format": 129}, "overlays": {"entries": [$entry]}}""".toByteArray(), "test", PackType.DATA)
        assertEquals(listOf("a"), metadata("""{"directory": "a", "min_format": 82, "max_format": 129}""")!!.activeOverlays())
        assertNull(metadata("""{"directory": "a", "min_format": 81, "max_format": 129}"""))
        assertEquals(listOf("a"), metadata("""{"directory": "a", "min_format": 81, "max_format": 129, "formats": [81, 129]}""")!!.activeOverlays())
        assertNull(metadata("""{"directory": "a/b", "min_format": 129, "max_format": 129}"""))
    }

    @Test
    fun `an enchantment that runs a function passes validation`() {
        folderPack("effects")
        val enchantment = "effects/data/test/enchantment/tick.json"
        write(
            enchantment,
            """
            {
                "description": {"text": "Tick callback"},
                "supported_items": "minecraft:stick",
                "weight": 1,
                "max_level": 1,
                "min_cost": {"base": 1, "per_level_above_first": 0},
                "max_cost": {"base": 10, "per_level_above_first": 0},
                "anvil_cost": 1,
                "slots": ["mainhand"],
                "effects": {
                    "minecraft:tick": [{"effect": {"type": "minecraft:run_function", "function": "test:tick"}}]
                }
            }
            """.trimIndent(),
        )
        write("effects/data/test/function/tick.mcfunction", "return 0\n")
        val packs = packs()
        val enabled = listOf("vanilla", "file/effects")
        assertTrue(packs.valid(enabled))
        write(enchantment, "{")
        assertFalse(packs.valid(enabled))
    }

    @Test
    fun `functions and function tags only log`() {
        assertTrue(passes("test/function/a.mcfunction" to "no such command\n", "test/tags/function/a.json" to "{"))
    }

    @Test
    fun `a sulfur cube archetype with an unknown loot condition passes validation`() {
        folderPack("archetypes")
        write(
            "archetypes/data/test/sulfur_cube_archetype/custom.json",
            """
            {
                "items": ["minecraft:stone"],
                "attribute_modifiers": [],
                "knockback_modifiers": {"horizontal_power": 1.0, "vertical_power": 1.0},
                "sound_settings": {
                    "hit_sound": "minecraft:entity.sulfur_cube.bounce",
                    "push_sound": "minecraft:entity.sulfur_cube.bounce",
                    "push_sound_impulse_threshold": 0.1,
                    "push_sound_cooldown": 5.0
                },
                "location_based_effects": [{
                    "effect": {"type": "minecraft:ignite", "duration": 1.0},
                    "requirements": {"type": "test:unmodeled_condition"}
                }]
            }
            """.trimIndent(),
        )
        assertTrue(packs().valid(listOf("vanilla", "file/archetypes")))
    }

    @Test
    fun `world presets with inline dimension types pass validation`() {
        folderPack("good")
        biome("good/data/test/worldgen/biome/odd.json")
        write("good/data/test/worldgen/world_preset/odd.json", """{"dimensions": {"minecraft:overworld": {"type": ${dimensionType()}, "generator": {"type": "minecraft:noise"}}}}""")
        val packs = packs()
        assertTrue(packs.valid(listOf("vanilla", "file/good")))
    }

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
    fun `unreadable flat preset values do not hide readable presets or settings`() {
        folderPack("flat")
        write("flat/data/test/worldgen/flat_level_generator_preset/unreadable.json", """{"display": {"id": "minecraft:stone"}, "settings": {}}""")
        write(
            "flat/data/test/worldgen/flat_level_generator_preset/partial.json",
            """
            {
                "display": "minecraft:stone",
                "settings": {
                    "layers": [{"block": {}, "height": 4}, {"block": "minecraft:stone", "height": 2}],
                    "biome": "minecraft:desert",
                    "lakes": true
                }
            }
            """.trimIndent(),
        )
        write("flat/data/minecraft/tags/worldgen/flat_level_generator_preset/visible.json", """{"replace": true, "values": ["test:unreadable", "test:partial"]}""")
        val packs = packs()
        val enabled = listOf("vanilla", "file/flat")
        assertTrue(packs.valid(enabled))
        val preset = packs.data(enabled).flatPresets.single()
        assertEquals(ResourceLocation("test", "partial"), preset.id)
        assertEquals("2*minecraft:stone;minecraft:desert", preset.settings.write())
        assertTrue(preset.settings.lakes)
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
        folderPack("sets", "data/test/worldgen/structure_set/towers.json")
        write("sets/data/test/tags/worldgen/structure_set/all.json", """{"values": []}""")
        val packs = packs()
        for (sets in listOf(listOf("test:towers"), listOf("#test:all"))) {
            assertTrue(packs.valid(listOf("vanilla", "file/sets"), FlatSettings.PLAINS, sets))
            assertFalse(packs.valid(listOf("vanilla"), FlatSettings.PLAINS, sets))
        }
        assertTrue(packs.valid(listOf("vanilla"), FlatSettings.PLAINS, listOf("villages", "minecraft:strongholds")))
    }

    private fun preset(type: String) = """{"dimensions": {"minecraft:overworld": {"type": $type, "generator": {"type": "minecraft:noise"}}}}"""

    @Test
    fun `a world preset with an unknown or malformed dimension type fails the validation`() {
        val file = "test/worldgen/world_preset/odd.json"
        assertTrue(passes(file to preset("\"minecraft:overworld_caves\"")))
        for (type in listOf("\"foo:missing\"", "\"Not an id\"", "5")) assertFalse(passes(file to preset(type)), type)
        assertTrue(passes(file to preset("\"foo:own\""), "foo/dimension_type/own.json" to dimensionType()))
    }

    @Test
    fun `current dimensions whose type is gone fail the validation`() {
        folderPack("types")
        write("types/data/foo/dimension_type/own.json", dimensionType())
        val inline = mapOf("minecraft:overworld" to mapOf("type" to Jackson.STRICT.readValue(dimensionType(), Map::class.java), "generator" to emptyMap<String, Any>()))
        val own = mapOf("minecraft:overworld" to mapOf("type" to "foo:own", "generator" to emptyMap<String, Any>()))
        val packs = packs()
        assertTrue(packs.valid(listOf("vanilla"), dimensions = inline))
        assertTrue(packs.valid(listOf("vanilla", "file/types"), dimensions = own))
        assertFalse(packs.valid(listOf("vanilla"), dimensions = own))
    }

    @Test
    fun `an inline dimension type stays inline through customization, a pack change and creation`() {
        folderPack("inline")
        val type = Jackson.STRICT.readValue(dimensionType(), Map::class.java)
        val nether = """{"type": "minecraft:the_nether", "generator": {"type": "minecraft:noise"}}"""
        write("inline/data/minecraft/worldgen/world_preset/flat.json", """{"dimensions": {"minecraft:the_nether": $nether, "overworld": {"type": ${dimensionType()}, "generator": {"type": "minecraft:flat", "settings": {"layers": []}}}}}""")
        write("inline/data/minecraft/worldgen/world_preset/single_biome_surface.json", """{"dimensions": {"minecraft:overworld": {"type": ${dimensionType()}, "generator": {"type": "minecraft:noise", "biome_source": {"type": "minecraft:fixed", "biome": "minecraft:desert"}}}}}""")
        val enabled = listOf("vanilla", "file/inline")
        val packs = packs()
        assertTrue(packs.valid(enabled))
        val data = packs.data(enabled)
        val state = WorldCreation("New World")
        state.reloaded(default.copy(enabled = enabled), data.types, data.flat, data.presets)
        fun overworld() = state.world("Test").creation!!.dimensions.getValue(WorldCreation.OVERWORLD)

        state.selectWorldType(WorldCreation.FLAT)
        assertEquals(type, overworld()["type"])
        state.overworld = WorldCreation.Overworld.Flat(FlatSettings(mutableListOf(FlatLayer(minecraft("stone"), 3))))
        assertEquals(type, overworld()["type"])
        assertEquals(listOf(WorldCreation.OVERWORLD, WorldCreation.NETHER), state.dimensions.keys.toList())
        assertTrue(packs.unstable(listOf("vanilla"), state.finalDimensions(packs)))

        state.selectWorldType(WorldCreation.SINGLE_BIOME)
        assertEquals(minecraft("desert"), state.biome())
        state.overworld = WorldCreation.Overworld.Fixed(minecraft("plains"))
        assertEquals(type, overworld()["type"])
        assertTrue(packs.valid(listOf("vanilla"), state.biome(), dimensions = state.dimensions))
        val plain = packs.data(listOf("vanilla"))
        state.reloaded(default, plain.types, plain.flat, plain.presets)
        assertEquals(type, overworld()["type"])
        assertEquals("minecraft:fixed", ((overworld()["generator"] as Map<*, *>)["biome_source"] as Map<*, *>)["type"])
        state.selectWorldType(WorldCreation.SINGLE_BIOME)
        assertEquals("minecraft:overworld", overworld()["type"])
    }
}
