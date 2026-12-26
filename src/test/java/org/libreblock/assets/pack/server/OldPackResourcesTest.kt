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

package org.libreblock.assets.pack.server

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.pack.DefinitionAssets
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.TestPacks
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.item.ItemDefinition
import org.libreblock.gui.rendering.models.item.ItemModelNode
import org.libreblock.gui.rendering.models.item.ItemTestUtil
import org.libreblock.gui.rendering.models.item.TestEnvironment
import org.libreblock.gui.rendering.models.item.TestOwner
import org.libreblock.gui.rendering.textures.atlas.AtlasDefinitionParser
import org.libreblock.gui.rendering.textures.atlas.PendingSprite
import org.libreblock.gui.rendering.textures.atlas.SpriteSource
import org.libreblock.gui.rendering.textures.atlas.SpriteSourceRunner
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.protocol.protocol.ProtocolDefinition
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.div

class OldPackResourcesTest {
    private val root: Path = Files.createTempDirectory("libreblock-old-packs")
    private var assets: PackStackAssetsManager? = null

    @AfterEach
    fun teardown() {
        assets?.unload()
        root.toFile().deleteRecursively()
    }

    private fun base() = DirectoryAssetsManager(TestPacks.directory(root / "base", mapOf(
        "assets/minecraft/items/stick.json" to """{"model":{"type":"minecraft:model","model":"minecraft:item/stick"},"swap_animation_scale":2.0}""",
        "assets/minecraft/items/stone.json" to """{"model":{"type":"minecraft:model","model":"minecraft:block/stone","tints":[{"type":"minecraft:constant","value":255}]}}""",
        "assets/minecraft/items/bow.json" to """{"model":{"type":"minecraft:condition","property":"minecraft:using_item","on_false":{"type":"minecraft:model","model":"minecraft:item/bow"},"on_true":{"type":"minecraft:model","model":"minecraft:item/bow_pulling_0"}}}""",
        "assets/minecraft/items/shield.json" to """{"model":{"type":"minecraft:special","base":"minecraft:item/shield","model":{"type":"minecraft:shield"}}}""",
    )))

    private fun join(protocol: Int, files: Map<String, String>) = join(protocol to files)

    /** A pack each of servers with these protocols, the lowest first. */
    private fun join(vararg layers: Pair<Int, Map<String, String>>): PackStackAssetsManager {
        val packs = layers.flatMapIndexed { index, (protocol, files) ->
            val entry = ServerPackEntry(UUID(0, 1L + index), null, null).apply { path = TestPacks.zip(root / "pack$index.zip", mapOf("pack.mcmeta" to """{"pack":{"pack_format":4,"description":"d"}}""") + files) }
            ServerPackSource(index).also { it.protocol = { protocol } }.build(listOf(entry))!!
        }
        return PackStackAssetsManager(base(), listOf(PackSources.vanilla { error("unused") }) + packs).also { it.load(); assets = it }
    }

    private fun PackStackAssetsManager.definition(id: ResourceLocation) = DefinitionAssets(this).own.json(ResourceLocation(id.namespace, "items/${id.path}.json"))?.let { ItemDefinition.parse(it) }

    private fun PackStackAssetsManager.drawn(stack: ItemStack, owner: TestOwner = TestOwner()): List<String> {
        val environment = TestEnvironment()
        environment.define(stack.item.identifier.path, definition(stack.item.identifier)!!)
        return environment.resolve(stack, owner = owner).layers.map { it.model.toString() }
    }

    private fun numbered(path: String, number: Int?) = ItemTestUtil.stack(path, components = number?.let { mapOf(minecraft("custom_model_data") to mapOf("floats" to listOf(it.toFloat()))) } ?: emptyMap())

    private val stick = """{"parent":"item/handheld","textures":{"layer0":"item/stick"},"overrides":[
        {"predicate":{"custom_model_data":1},"model":"item/wand"},{"predicate":{"custom_model_data":5},"model":"test:item/staff"}]}"""

    @Test
    fun `custom model data chooses the last case it reaches`() {
        for (protocol in listOf(404, 477, 763, 765, 768)) {
            val assets = join(protocol, mapOf("assets/minecraft/models/item/stick.json" to stick, "assets/minecraft/models/item/wand.json" to """{"parent":"item/stick"}"""))
            assertEquals(listOf("minecraft:item/stick"), assets.drawn(numbered("stick", null)), "protocol $protocol")
            assertEquals(listOf("minecraft:item/wand"), assets.drawn(numbered("stick", 4)))
            assertEquals(listOf("test:item/staff"), assets.drawn(numbered("stick", 5)))
            assertEquals(listOf("test:item/staff"), assets.drawn(numbered("stick", 90)))
            assertEquals(2.0f, assets.definition(minecraft("stick"))!!.swapAnimationScale)
            assets.unload()
        }
    }

    @Test
    fun `a pack of a current server is left as it is`() {
        for (protocol in listOf(ProtocolDefinition.PROTOCOL_VERSION, 769)) {
            val assets = join(protocol, mapOf("assets/minecraft/models/item/stick.json" to stick, "assets/minecraft/models/item/wand.json" to "{}"))
            assertEquals(listOf("minecraft:item/stick"), assets.drawn(numbered("stick", 1)))
            assertNull(assets.definition(minecraft("wand")))
            assertNull(assets.getOrNull(TextureAtlasType.ITEMS.definitionPath))
            assets.unload()
        }
    }

    @Test
    fun `every predicate of a case must match`() {
        val assets = join(340, mapOf("assets/minecraft/models/item/bow.json" to """{"parent":"item/generated","textures":{"layer0":"items/bow_standby"},"overrides":[
            {"predicate":{"damaged":0,"damage":0.5},"model":"item/custom/long_bow"},
            {"predicate":{"damaged":0,"damage":0.5,"pulling":1},"model":"item/custom/long_bow_pulled"},
            {"predicate":{"unknown":0},"model":"item/custom/never"}]}"""))
        fun bow(damage: Int) = ItemTestUtil.stack("bow", components = mapOf(minecraft("max_damage") to 100, minecraft("damage") to damage, minecraft("unbreakable") to Unit))
        val worn = bow(50)
        assertEquals(listOf("minecraft:item/custom/long_bow"), assets.drawn(worn))
        assertEquals(listOf("minecraft:item/custom/long_bow_pulled"), assets.drawn(worn, TestOwner(useStack = worn)))
        assertEquals(listOf("minecraft:item/bow"), assets.drawn(bow(49)))
        val new = bow(0)
        assertEquals(listOf("minecraft:item/bow_pulling_0"), assets.drawn(new, TestOwner(useStack = new)))
    }

    @Test
    fun `the pack's model replaces a plain definition and keeps its colours`() {
        val assets = join(763, mapOf("assets/minecraft/models/item/stone.json" to """{"parent":"block/cube_all","overrides":[{"predicate":{"custom_model_data":1},"model":"item/gem"}]}"""))
        assertEquals(listOf("minecraft:item/stone"), assets.drawn(numbered("stone", null)))
        val node = assets.definition(minecraft("stone"))!!.model as ItemModelNode.Overrides
        assertEquals(listOf(1, 1), node.children().map { (it as ItemModelNode.Model).tints.size })
    }

    @Test
    fun `a model drawn by code stays with the definition that knows it`() {
        val assets = join(763, mapOf(
            "assets/minecraft/models/item/shield.json" to """{"parent":"builtin/entity","overrides":[{"predicate":{"custom_model_data":7},"model":"item/tower"},{"predicate":{"blocking":1},"model":"item/shield_blocking"}]}""",
            "assets/minecraft/models/item/shield_blocking.json" to """{"parent":"builtin/entity"}""",
            "assets/minecraft/models/item/tower.json" to """{"elements":[]}""",
        ))
        val node = assets.definition(minecraft("shield"))!!.model as ItemModelNode.Overrides
        assertTrue(node.fallback is ItemModelNode.Special)
        assertEquals(listOf("minecraft:item/tower"), assets.drawn(numbered("shield", 7)))
    }

    @Test
    fun `a stack can name an item model of the pack`() {
        val files = mapOf("assets/test/models/item/hat/red.json" to """{"parent":"minecraft:item/generated"}""")
        val id = ResourceLocation("test", "hat/red")
        join(768, files).let { assets ->
            assertTrue(ResourceLocation("test", "items/hat/red.json") in assets.listAssets("items/", ".json"))
            assertEquals("test:item/hat/red", (assets.definition(id)!!.model as ItemModelNode.Model).model.toString())
        }
    }

    private fun PackStackAssetsManager.singles() = getOrNull(TextureAtlasType.ITEMS.definitionPath)?.use { AtlasDefinitionParser.parse(it.readBytes()) }?.map { (it as SpriteSource.Single).resource.toString() }

    @Test
    fun `textures join the items atlas from wherever the pack keeps them`() {
        val assets = join(754, mapOf(
            "assets/minecraft/models/item/stick.json" to stick,
            "assets/test/models/item/staff.json" to """{"textures":{"0":"test:weapons/staff","1":"block/stone","2":"item/stick","3":"test:gone","particle":"#0"}}""",
            "assets/minecraft/models/item/stone.json" to """{"textures":{"all":"block/stone"}}""",
            "assets/test/textures/weapons/staff.png" to "",
        ))
        assertEquals(setOf("test:weapons/staff", "minecraft:block/stone"), assets.singles()?.toSet())
    }

    @Test
    fun `files from before 1_13 are found under their new names`() {
        val assets = join(340, mapOf(
            "assets/minecraft/textures/items/apple_golden.png" to "apple",
            "assets/minecraft/textures/items/apple_golden.png.mcmeta" to "{}",
            "assets/minecraft/textures/blocks/planks_oak.png" to "planks",
            "assets/minecraft/textures/items/own.png" to "own",
            "assets/minecraft/models/item/golden_apple.json" to """{"textures":{"layer0":"items/own","layer1":"minecraft:items/apple_golden","layer2":"#x"}}""",
            "assets/minecraft/models/item/snow_layer.json" to """{"parent":"item/golden_apple"}""",
        ))
        fun text(path: String) = assets.getOrNull(minecraft(path))?.use { it.readBytes().decodeToString() }
        assertEquals("apple", text("textures/item/golden_apple.png"))
        assertEquals("{}", text("textures/item/golden_apple.png.mcmeta"))
        assertEquals("planks", text("textures/block/oak_planks.png"))
        assertEquals("own", text("textures/item/own.png"))
        assertNull(text("textures/item/apple_golden.png"))
        assertTrue(minecraft("textures/item/golden_apple.png") in assets.listAssets("textures/item/", ".png"))
        assertFalse(assets.listAssets("textures/", ".png").any { it.path.startsWith("textures/items/") })
        fun model(path: String) = DefinitionAssets(assets).own.json(minecraft("models/item/$path.json"))
        assertEquals("item/golden_apple", model("snow")!!["parent"])
        assertEquals(mapOf("layer0" to "item/own", "layer1" to "item/golden_apple", "layer2" to "#x"), model("golden_apple")!!["textures"])
        assertNull(model("snow_layer"))
    }

    @Test
    fun `names of before 1_13 become those of today and back`() {
        val files = RenamedFiles.since(340)
        assertEquals("textures/item/golden_apple.png", files.current("textures/items/apple_golden.png"))
        assertEquals(listOf("textures/items/apple_golden.png", "textures/items/golden_apple.png", "textures/item/golden_apple.png"), files.old("textures/item/golden_apple.png"))
        assertEquals("lang/en_us.json", files.current("lang/en_us.json"))
        val model = files.content("models/item/a.json", mapOf("parent" to "item/generated", "textures" to mapOf("a" to "items/own", "b" to "minecraft:blocks/planks_oak", "c" to "#a", "d" to "test:items/x"), "overrides" to listOf(mapOf("predicate" to mapOf("damage" to 0.5), "model" to "item/own"))))
        assertEquals(mapOf("a" to "item/own", "b" to "block/oak_planks", "c" to "#a", "d" to "test:items/x"), model["textures"])
        assertEquals("item/own", ((model["overrides"] as List<*>)[0] as Map<*, *>)["model"])
    }

    @Test
    fun `names follow every later release up to today`() {
        for ((protocol, old) in mapOf(340 to "textures/items/dye_powder_red.png", 404 to "textures/item/rose_red.png", 477 to "textures/item/red_dye.png")) {
            assertEquals("textures/item/red_dye.png", RenamedFiles.since(protocol).current(old))
            assertEquals(old, RenamedFiles.since(protocol).old("textures/item/red_dye.png").first())
        }
        for ((protocol, old) in mapOf(340 to "models/item/tall_grass.json", 404 to "models/item/grass.json", 763 to "models/item/grass.json", 765 to "models/item/short_grass.json")) {
            assertEquals("models/item/short_grass.json", RenamedFiles.since(protocol).current(old), "protocol $protocol")
        }
        assertEquals("models/item/grass_block.json", RenamedFiles.since(340).current("models/item/grass.json"))
        assertEquals("textures/block/quartz_pillar_side.png", RenamedFiles.since(47).current("textures/blocks/quartz_block_lines.png"))
        assertEquals("blockstates/grass.json", RenamedFiles.since(340).current("blockstates/grass.json"))
        assertEquals("blockstates/short_grass.json", RenamedFiles.since(763).current("blockstates/grass.json"))
        assertEquals("models/block/jungle_fence_gate_wall_open.json", RenamedFiles.since(340).current("models/block/jungle_wall_gate_open.json"))
        assertTrue(RenamedFiles.since(ProtocolDefinition.PROTOCOL_VERSION).isEmpty)
    }

    @Test
    fun `files from after 1_13 are found under their new names`() {
        val assets = join(763, mapOf(
            "assets/minecraft/textures/block/grass.png" to "grass",
            "assets/minecraft/models/item/grass.json" to """{"parent":"item/generated","textures":{"layer0":"block/grass"},"overrides":[{"predicate":{"custom_model_data":1},"model":"item/scute"}]}""",
            "assets/minecraft/models/item/scute.json" to "{}",
            "assets/minecraft/blockstates/grass.json" to """{"variants":{"":[{"model":"minecraft:block/grass"},{"model":"test:block/grass"}]}}""",
        ))
        assertEquals("grass", assets.getOrNull(minecraft("textures/block/short_grass.png"))?.use { it.readBytes().decodeToString() })
        val source = DefinitionAssets(assets).own
        assertEquals(mapOf("layer0" to "block/short_grass"), source.json(minecraft("models/item/short_grass.json"))!!["textures"])
        assertEquals(mapOf("" to listOf(mapOf("model" to "block/short_grass"), mapOf("model" to "test:block/grass"))), source.json(minecraft("blockstates/short_grass.json"))!!["variants"])
        val node = assets.definition(minecraft("short_grass"))!!.model as ItemModelNode.Overrides
        assertEquals(listOf("minecraft:item/turtle_scute", "minecraft:item/short_grass"), node.children().map { (it as ItemModelNode.Model).model.toString() })
    }

    @Test
    fun `item definitions of 1_21_4 are renamed but not made up`() {
        val assets = join(769, mapOf(
            "assets/minecraft/items/chain.json" to """{"model":{"type":"minecraft:model","model":"minecraft:item/chain"}}""",
            "assets/minecraft/models/item/chain.json" to "{}",
        ))
        assertEquals("minecraft:item/iron_chain", (assets.definition(minecraft("iron_chain"))!!.model as ItemModelNode.Model).model.toString())
        assertNull(assets.definition(minecraft("chain")))
    }

    private fun PackStackAssetsManager.text(path: String) = getOrNull(minecraft(path))?.use { it.readBytes().decodeToString() }

    @Test
    fun `fonts name renamed textures of the pack and of the default pack`() {
        fun font(file: String) = """{"providers":[{"type":"bitmap","file":"$file","ascent":7,"chars":["a"]},{"type":"ttf","file":"item/chain.ttf"},{"type":"space","advances":{" ":4}}]}"""
        for (own in listOf(true, false)) {
            val assets = join(770, mapOf("assets/minecraft/font/default.json" to font("minecraft:item/chain.png"), "assets/test/font/other.json" to font("test:item/chain.png")) + if (own) mapOf("assets/minecraft/textures/item/chain.png" to "chain") else emptyMap())
            val providers = assets[minecraft("font/default.json")].readJsonObject()["providers"] as List<*>
            assertEquals(mapOf("type" to "bitmap", "file" to "item/iron_chain.png", "ascent" to 7, "chars" to listOf("a")), providers[0])
            assertEquals("item/chain.ttf", (providers[1] as Map<*, *>)["file"])
            assertEquals(if (own) "chain" else null, assets.text("textures/item/iron_chain.png"))
            assertEquals(if (own) "chain" else null, assets.text("textures/item/chain.png"))
            assertEquals(font("test:item/chain.png"), assets.getOrNull(ResourceLocation("test", "font/other.json"))!!.use { it.readBytes().decodeToString() })
            assets.unload()
        }
    }

    /** The sprites of an items atlas with these [sources] of a pack with the texture `item/chain`, and their files. */
    private fun sprites(sources: String, vararg files: Pair<String, String>): Map<String, String?> {
        val assets = join(770, mapOf("assets/minecraft/atlases/items.json" to """{"sources":[$sources]}""", "assets/minecraft/textures/item/chain.png" to "", "assets/minecraft/textures/item/apple.png" to "", "assets/minecraft/textures/custom/own.png" to "") + files)
        val pending = SpriteSourceRunner.run(AtlasDefinitionParser.parse(assets[TextureAtlasType.ITEMS.definitionPath].use { it.readBytes() })!!, assets)
        assets.unload()
        return pending.entries.associate { (id, sprite) -> id.path to (sprite as? PendingSprite.File)?.file?.path }
    }

    @Test
    fun `atlases name renamed textures and sprites`() {
        assertEquals(mapOf("item/iron_chain" to "textures/item/iron_chain.png"), sprites("""{"type":"single","resource":"item/chain"}"""))
        assertEquals(mapOf("item/iron_chain" to "textures/custom/own.png"), sprites("""{"type":"minecraft:single","resource":"minecraft:custom/own","sprite":"minecraft:item/chain"}"""))
        assertEquals(setOf("item/iron_chain", "custom/part"), sprites("""{"type":"unstitch","resource":"item/chain","regions":[{"sprite":"item/chain","x":0,"y":0,"width":1,"height":1},{"sprite":"custom/part","x":0,"y":0,"width":1,"height":1}]}""").keys)
        assertEquals(setOf("item/iron_chain_gold", "item/chain_gold"), sprites("""{"type":"paletted_permutations","textures":["item/chain"],"palette_key":"trims/key","permutations":{"gold":"trims/gold"}}""").keys)
    }

    /** The sprites of a palette source of [texture] in a pack of 1.21.8 or 1.12.2 over [lower], and the files they are made of. */
    private fun paletted(texture: String, lower: Pair<Int, List<String>>, own: List<String> = emptyList(), protocol: Int = 770): Map<String, String> {
        fun files(names: List<String>) = names.associate { "assets/minecraft/textures/$it.png" to "" }
        val atlas = """{"sources":[{"type":"paletted_permutations","textures":["$texture"],"palette_key":"key","permutations":{"gold":"gold"}}]}"""
        val assets = join(lower.first to files(lower.second), protocol to files(own) + ("assets/minecraft/atlases/items.json" to atlas))
        val pending = SpriteSourceRunner.run(AtlasDefinitionParser.parse(assets[TextureAtlasType.ITEMS.definitionPath].use { it.readBytes() })!!, assets)
        assets.unload()
        return pending.entries.associate { (id, sprite) -> id.path to (sprite as PendingSprite.Paletted).baseFile.path.removePrefix("textures/").removeSuffix(".png") }
    }

    @Test
    fun `palette variants of a renamed texture that only a lower pack has`() {
        val today = ProtocolDefinition.PROTOCOL_VERSION to listOf("item/iron_chain")
        val variants = mapOf("item/iron_chain_gold" to "item/iron_chain", "item/chain_gold" to "item/iron_chain")
        assertEquals(variants, paletted("item/chain", today))
        assertEquals(variants, paletted("minecraft:item/chain", today))
        assertEquals(mapOf("item/iron_chain_gold" to "item/iron_chain", "item/chain_gold" to "item/chain"), paletted("item/chain", 770 to listOf("item/chain")))
        assertEquals(mapOf("item/iron_chain_gold" to "item/iron_chain", "item/chain_gold" to "item/chain"), paletted("item/chain", today, own = listOf("item/chain")))
        assertEquals(emptyMap<String, String>(), paletted("item/chain", ProtocolDefinition.PROTOCOL_VERSION to listOf("item/apple")))
        assertEquals(mapOf("item/red_dye_gold" to "item/red_dye", "items/dye_powder_red_gold" to "item/red_dye"), paletted("items/dye_powder_red", ProtocolDefinition.PROTOCOL_VERSION to listOf("item/red_dye"), protocol = 340))
    }

    @Test
    fun `palettes of an old pack are found where it keeps them`() {
        val own = join(ProtocolDefinition.PROTOCOL_VERSION to emptyMap(), 770 to mapOf(
            "assets/own/textures/pal/old.png" to "old",
            "assets/own/textures/pal/both.png" to "old", "assets/own/textures/palettes/pal/both.png" to "today",
            "assets/minecraft/textures/trims/gold.png" to "trim",
        ))
        fun read(namespace: String, path: String) = own.getOrNull(ResourceLocation(namespace, "textures/palettes/$path.png"))?.use { it.readBytes().decodeToString() }
        assertEquals(listOf("old", "today", "trim", null), listOf(read("own", "pal/old"), read("own", "pal/both"), read("minecraft", "trims/gold"), read("own", "pal/none")))
        own.unload()
        val today = join(ProtocolDefinition.PROTOCOL_VERSION to mapOf("assets/own/textures/pal/old.png" to "old"))
        assertNull(today.getOrNull(ResourceLocation("own", "textures/palettes/pal/old.png")))
    }

    @Test
    fun `real palettes are looked up across layers before legacy palettes`() {
        val assets = join(769 to mapOf(
            "assets/minecraft/textures/palettes/trims/gold.png" to "lower palette",
            "assets/minecraft/textures/trims/iron.png" to "lower alias",
            "assets/minecraft/textures/palettes/trims/copper.png" to "lower copper",
        ), 769 to mapOf(
            "assets/minecraft/textures/trims/gold.png" to "upper texture",
            "assets/minecraft/textures/trims/iron.png" to "upper alias",
            "assets/minecraft/textures/palettes/trims/copper.png" to "upper copper",
        ))
        for ((metal, expected) in mapOf("gold" to "lower palette", "iron" to "upper alias", "copper" to "upper copper")) {
            val palette = "textures/palettes/trims/$metal.png"
            assertEquals(expected, assets.text(palette), palette)
            assertEquals(expected, TextureAssetAccess.getTopBytes(assets, minecraft(palette))?.decodeToString(), palette)
        }
        assertEquals("upper texture", assets.text("textures/trims/gold.png"))
    }

    @Test
    fun `directories and filters of an atlas know the old names`() {
        val directory = """{"type":"directory","source":"item","prefix":"other/"}"""
        assertEquals(setOf("other/chain", "other/iron_chain", "other/apple"), sprites(directory).keys)
        val items = """{"type":"directory","source":"item","prefix":"item/"}"""
        for (path in listOf("^item/chain$", "/ch")) assertEquals(setOf("item/apple"), sprites("""$items,{"type":"filter","pattern":{"path":"$path"}}""").keys)
        assertEquals(3, sprites("""$items,{"type":"filter","pattern":{"namespace":"test","path":"item/chain"}}""").size)
    }

    @Test
    fun `a directory mapped to renamed names gives its sprites those of today`() {
        val chain = "assets/minecraft/textures/custom/chain.png" to ""
        fun files(vararg files: Pair<String, String>) = sprites("""{"type":"directory","source":"custom","prefix":"item/"}""", *files)
        assertEquals(mapOf("item/own" to "textures/custom/own.png", "item/chain" to "textures/custom/chain.png", "item/iron_chain" to "textures/custom/chain.png"), files(chain))
        assertEquals("textures/custom/iron_chain.png", files(chain, "assets/minecraft/textures/custom/iron_chain.png" to "")["item/iron_chain"])
        assertEquals(setOf("item/own"), files().keys)
    }

    @Test
    fun `the filter of a pack hides renamed files`() {
        val lower = listOf("textures/item/iron_chain.png", "textures/item/iron_chain.png.mcmeta", "textures/item/apple.png", "models/item/iron_chain.json").associate { "assets/minecraft/$it" to "x" }
        val filter = """{"pack":{"pack_format":55,"description":"d"},"filter":{"block":[{"namespace":"minecraft","path":"textures/item/chain.png"}]}}"""
        val assets = join(ProtocolDefinition.PROTOCOL_VERSION to lower, 770 to mapOf("pack.mcmeta" to filter))
        assertNull(assets.text("textures/item/iron_chain.png"))
        assertNull(assets.text("textures/item/iron_chain.png.mcmeta"))
        assertEquals("x", assets.text("textures/item/apple.png"))
        assertEquals("x", assets.text("models/item/iron_chain.json"))
    }

    @Test
    fun `packs from before 1_13 can use the directories of today`() {
        val assets = join(340, mapOf(
            "assets/minecraft/textures/item/foo.png" to "foo",
            "assets/minecraft/textures/block/bar.png" to "bar",
            "assets/minecraft/textures/item/both.png" to "today",
            "assets/minecraft/textures/items/both.png" to "old",
            "assets/minecraft/textures/item/rose_red.png" to "dye",
            "assets/minecraft/models/item/stick.json" to """{"textures":{"layer0":"item/foo","layer1":"block/bar"}}""",
        ))
        assertEquals(mapOf("layer0" to "item/foo", "layer1" to "block/bar"), DefinitionAssets(assets).own.json(minecraft("models/item/stick.json"))!!["textures"])
        for ((path, text) in mapOf("item/foo" to "foo", "block/bar" to "bar", "item/both" to "old", "item/red_dye" to "dye")) assertEquals(text, assets.text("textures/$path.png"), path)
        for (file in assets.listAssets("textures/", ".png")) assertTrue(assets.getOrNull(file)?.also { it.close() } != null, file.toString())
    }

    @Test
    fun `an image keeps the metadata of its own name`() {
        val stale = mapOf("assets/minecraft/textures/block/grass.png" to "old", "assets/minecraft/textures/block/short_grass.png" to "new", "assets/minecraft/textures/block/short_grass.png.mcmeta" to "stale")
        for ((files, metadata) in listOf(stale to null, stale + ("assets/minecraft/textures/block/grass.png.mcmeta" to "own") to "own")) {
            val assets = join(763, files)
            val texture = TextureAssetAccess.getTopWithMeta(assets, minecraft("textures/block/short_grass.png"))!!
            assertEquals("old", texture.data.decodeToString())
            assertEquals(metadata, texture.meta?.decodeToString())
            assertEquals(metadata, assets.text("textures/block/short_grass.png.mcmeta"))
            assertEquals(metadata != null, minecraft("textures/block/short_grass.png.mcmeta") in assets.listAssets("textures/block/", ".mcmeta"))
            assets.unload()
        }
    }

    private fun paper(number: Int, model: String) = mapOf("assets/minecraft/models/item/paper.json" to """{"parent":"item/generated","overrides":[{"predicate":{"custom_model_data":$number},"model":"item/$model"}]}""", "assets/minecraft/models/item/$model.json" to "{}")

    @Test
    fun `an old pack replaces the definitions of the old pack below it`() {
        val assets = join(763 to paper(1, "lower"), 763 to paper(2, "upper"))
        assertEquals(listOf("minecraft:item/paper"), assets.drawn(numbered("paper", 1)))
        assertEquals(listOf("minecraft:item/upper"), assets.drawn(numbered("paper", 2)))
    }

    @Test
    fun `an old pack applies over the nearest definition of today's format`() {
        val today = """{"model":{"type":"minecraft:condition","property":"minecraft:damaged","on_false":{"type":"minecraft:model","model":"test:item/middle"},"on_true":{"type":"minecraft:model","model":"test:item/worn"}}}"""
        val assets = join(763 to paper(1, "lower"), ProtocolDefinition.PROTOCOL_VERSION to mapOf("assets/minecraft/items/paper.json" to today), 763 to paper(2, "upper"))
        assertEquals(listOf("test:item/middle"), assets.drawn(numbered("paper", null)))
        assertEquals(listOf("test:item/middle"), assets.drawn(numbered("paper", 1)))
        assertEquals(listOf("minecraft:item/upper"), assets.drawn(numbered("paper", 2)))
    }

    /** The files of a pack in memory; counts how often each is read. */
    private class CountedPack(private val files: Map<String, String>) : PackResources {
        val reads = HashMap<String, Int>()
        override val name = "counted"
        override val namespaces = setOf("minecraft")
        override fun root(file: String): ByteArray? = null
        override fun has(namespace: String, path: String) = namespace == "minecraft" && path in files
        override fun read(namespace: String, path: String): ByteArray? {
            if (!has(namespace, path)) return null
            reads.merge(path, 1, Int::plus)
            return files.getValue(path).toByteArray()
        }
        override fun list(namespace: String, directory: String) = files.keys.filter { it.startsWith("$directory/") }
    }

    private fun old(pack: CountedPack, bytes: Long = OldPackResources.MAX_BYTES, overrides: Int = OldPackResources.MAX_OVERRIDES, textures: Int = OldPackResources.MAX_TEXTURES) = OldPackResources(pack, RenamedFiles.since(763), true, false, bytes, overrides, textures)

    /** Asks for the atlas and every definition twice; the reads of each model. */
    private fun CountedPack.use(resources: OldPackResources = old(this)): Map<String, Int> {
        repeat(2) {
            resources.namespaces
            for (file in resources.list("minecraft", "items")) {
                assertTrue(resources.has("minecraft", file))
                assertTrue(resources.read("minecraft", file) != null)
            }
        }
        return reads
    }

    private fun overriding(count: Int, parent: String, model: (Int) -> String) = """{"parent":"$parent","textures":{"0":"custom/own"},"overrides":[${(1..count).joinToString(",") { """{"predicate":{"custom_model_data":$it},"model":"${model(it)}"}""" }}]}"""

    @Test
    fun `a model that is its own parent is read once for all overrides`() {
        val pack = CountedPack((1..5).associate { "models/item/a$it.json" to overriding(2000, "item/loop") { "item/loop" } } + ("models/item/loop.json" to """{"parent":"item/loop","textures":{"0":"custom/loop"}}"""))
        assertEquals((1..5).associate { "models/item/a$it.json" to 1 } + ("models/item/loop.json" to 1), pack.use())
        val atlas = old(pack).read("minecraft", "atlases/items.json")!!.decodeToString()
        assertTrue("minecraft:custom/loop" in atlas && "minecraft:custom/own" in atlas, atlas)
    }

    @Test
    fun `models that are each other's parents are read once`() {
        val pack = CountedPack(mapOf("models/item/a.json" to overriding(10, "item/b") { "item/b" }, "models/item/b.json" to """{"parent":"item/a"}"""))
        assertEquals(mapOf("models/item/a.json" to 1, "models/item/b.json" to 1), pack.use())
    }

    @Test
    fun `every model of a long chain is read once and gets what the last one has`() {
        val length = 3000
        val pack = CountedPack((0 until length).associate { "models/item/m$it.json" to """{"parent":"item/m${it + 1}"}""" } + ("models/item/m$length.json" to """{"parent":"builtin/entity","textures":{"0":"custom/end"}}"""))
        val resources = old(pack)
        assertEquals((0..length).associate { "models/item/m$it.json" to 1 }, pack.use(resources))
        assertTrue("\"special\":true" in resources.read("minecraft", "items/m0.json")!!.decodeToString())
        assertTrue("minecraft:custom/end" in resources.read("minecraft", "atlases/items.json")!!.decodeToString())
    }

    @Test
    fun `many overrides with one parent read it once`() {
        val count = 3000
        val pack = CountedPack((1..count).associate { "models/custom/c$it.json" to """{"parent":"custom/base"}""" } + mapOf("models/item/paper.json" to overriding(count, "item/generated") { "custom/c$it" }, "models/custom/base.json" to """{"textures":{"0":"custom/base"}}"""))
        val reads = pack.use()
        assertEquals(count + 2, reads.size)
        assertEquals(setOf(1), reads.values.toSet())
    }

    @Test
    fun `one pack can only cost so much`() {
        fun cases(resources: OldPackResources, item: String) = resources.read("minecraft", "items/$item.json")!!.decodeToString().split("\"predicate\"").size - 1
        val pack = CountedPack(listOf("a", "b", "c").associate { "models/item/$it.json" to overriding(10, "item/generated") { "item/a" } })
        val few = old(pack, overrides = 25)
        assertEquals(listOf(10, 10, 0), listOf("a", "b", "c").map { cases(few, it) })
        assertTrue(few.has("minecraft", "items/c.json"))
        val atlas = old(CountedPack(listOf("a", "b").associate { "models/item/$it.json" to """{"textures":{"0":"custom/${it}0","1":"custom/${it}1"}}""" }), textures = 3).read("minecraft", "atlases/items.json")!!.decodeToString()
        assertEquals(listOf(true, true, false, false), listOf("a0", "a1", "b0", "b1").map { "minecraft:custom/$it" in atlas })
        val small = old(pack, bytes = 1)
        assertEquals(10, cases(small, "a"))
        assertFalse(small.has("minecraft", "items/b.json"))
        assertTrue(small.has("minecraft", "models/item/b.json"))
    }
}
