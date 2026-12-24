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

package org.libreblock.data.registries.registries.synced

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.client.crash.CrashReportSection
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.biomes.GrassColorModifiers
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.enchantment.EnchantmentValues
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.ItemRegistry
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.instrument.InstrumentUse
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.ParticleDataFactories
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.world.environment.AmbientAttributeParser
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.environment.Timelines
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.models.item.BakedItemModel
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.item.ItemModelEnvironment
import org.libreblock.gui.rendering.models.item.ItemRangeProperty
import org.libreblock.gui.rendering.models.item.ItemResolveContext
import org.libreblock.gui.rendering.tint.BiomeInfoNoise
import org.libreblock.gui.rendering.tint.sampler.SampledColor
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.DryFoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

@Test(groups = ["registries"])
class SyncedRegistriesTest {
    private val trimPattern = minecraft("trim_pattern")
    private val enchantment = minecraft("enchantment")
    private val item = minecraft("item")

    private val cost = mapOf("base" to 1, "per_level_above_first" to 1)
    private val sharpness = mapOf("description" to "Sharpness", "supported_items" to emptyList<String>(), "weight" to 10, "max_level" to 5, "min_cost" to cost, "max_cost" to cost, "anvil_cost" to 1, "slots" to listOf("mainhand"))
    private val pattern = mapOf("asset_id" to "minecraft:a", "description" to "a")

    private fun registries() = Registries(version = IT.VERSION)

    private fun rl(path: String) = minecraft(path)

    private fun valid(registry: ResourceLocation): Any = when (registry.path) {
        "wolf_variant" -> mapOf("wild" to "minecraft:a", "tame" to "minecraft:a", "angry" to "minecraft:a").let { mapOf("assets" to it, "baby_assets" to it) }
        "painting_variant" -> mapOf("asset_id" to "minecraft:a", "width" to 1, "height" to 1)
        "wolf_sound_variant", "pig_sound_variant", "cat_sound_variant", "chicken_sound_variant" -> mapOf("adult_sounds" to emptyMap<String, Any>(), "baby_sounds" to emptyMap<String, Any>())
        "damage_type" -> mapOf("message_id" to "a", "scaling" to "never", "exhaustion" to 0.0f)
        "trim_material" -> mapOf("palette_id" to "minecraft:a", "description" to "a")
        "block_transformer" -> listOf(mapOf("block_state_provider" to mapOf("type" to "minecraft:rule_based", "rules" to emptyList<Any>())))
        "dispense_behavior" -> listOf(mapOf("type" to "minecraft:drop_item"))
        "jukebox_song" -> mapOf("sound_event" to "minecraft:ui.button.click", "description" to "a", "length_in_seconds" to 1.0f, "comparator_output" to 0)
        "instrument" -> mapOf("sound_event" to "minecraft:ui.button.click", "description" to "a", "use_duration" to 1.0f, "range" to 1.0f)
        else -> mapOf("asset_id" to "minecraft:a", "baby_asset_id" to "minecraft:a")
    }

    /** A collector holding one entry in each registry that must not be empty. */
    private fun collector() = SyncedRegistryCollector().apply {
        for (registry in SyncedRegistries.NON_EMPTY) addEntries(registry, listOf(rl("a") to valid(registry)))
    }

    private fun SyncedRegistryCollector.finish(registries: Registries, tags: TagManager = TagManager(), repository: KnownPackRepository = KnownPackRepository.EMPTY) = finish(registries, tags, repository, setOf(item))

    private fun ids(vararg ids: Int) = ids

    private fun dimension(minY: Int, height: Int, logicalHeight: Int) = mapOf(
        "has_skylight" to 1.toByte(), "has_ceiling" to 0.toByte(), "has_ender_dragon_fight" to 0.toByte(), "coordinate_scale" to 1.0, "ambient_light" to 0.0f,
        "min_y" to minY, "height" to height, "logical_height" to logicalHeight, "infiniburn" to "#minecraft:infiniburn_overworld",
        "monster_spawn_light_level" to 0, "monster_spawn_block_light_limit" to 0,
    )

    private fun timeline(period: Int?, keyframes: List<Int> = listOf(0), marker: Int? = null): Map<String, Any?> {
        val data = linkedMapOf<String, Any?>("clock" to "minecraft:overworld")
        period?.let { data["period_ticks"] = it }
        data["tracks"] = mapOf("minecraft:visual/sky_color" to mapOf("keyframes" to keyframes.map { mapOf("ticks" to it, "value" to 0) }))
        marker?.let { data["time_markers"] = mapOf("minecraft:noon" to it) }
        return data
    }

    /** The entry decodes, with the [expected] fields. */
    private fun repaired(registry: String, data: Any?, vararg expected: Pair<String, Any?>) {
        val entry = SyncedSchemas.decode(rl(registry), data) as Map<*, *>
        assertEquals(expected.map { entry[it.first] }, expected.map { it.second })
    }

    /** The entry finishes the configuration, and holds the named [fields] as they were sent. */
    private fun kept(registry: String, data: Any, vararg fields: String) {
        val registries = registries()
        finishWith(registry, data, registries)
        val entry = registries.syncedData[rl(registry)]!![rl("x")]
        if (fields.isEmpty()) return assertEquals(entry, data)
        for (field in fields) assertEquals((entry as Map<*, *>)[field], (data as Map<*, *>)[field], field)
    }

    fun `known packs select exact triples in server order`() {
        val none = KnownPackSource { _, _ -> null }
        val repository = KnownPackRepository(mapOf(KnownPack("minecraft", "core", "26.4") to none, KnownPack("minecraft", "redstone_experiments", "26.4") to none))
        val offered = listOf(KnownPack("custom", "p", "1"), KnownPack("minecraft", "core", "26.4"), KnownPack("minecraft", "core", "26.3"))
        assertEquals(repository.select(offered), listOf(KnownPack("minecraft", "core", "26.4")))
    }

    fun `known packs load absent entries from the last selected pack`() {
        fun pack(vararg entries: Pair<String, Any>) = KnownPackSource { registry, entry -> entries.toMap()["${entry.namespace}:${registry.path}/${entry.path}"] }
        val first = pack("minecraft:trim_pattern/a" to mapOf("asset_id" to "minecraft:first", "description" to "a"), "minecraft:trim_pattern/broken" to mapOf("asset_id" to "minecraft:first"))
        val second = pack("minecraft:trim_pattern/a" to mapOf("asset_id" to "minecraft:second", "description" to "a"))
        val selected = listOf(KnownPack("minecraft", "core", "26.4"), KnownPack("minecraft", "extra", "26.4"))
        val repository = KnownPackRepository(mapOf(selected[0] to first, selected[1] to second))

        val registries = registries()
        collector().apply { packs = selected; addEntries(trimPattern, listOf(rl("a") to null)) }.finish(registries, repository = repository)
        assertEquals((registries.syncedData[trimPattern]!![rl("a")] as Map<*, *>)["asset_id"], "minecraft:second")

        assertThrows { collector().apply { packs = selected; addEntries(trimPattern, listOf(rl("missing") to null)) }.finish(registries(), repository = repository) }
        collector().apply { packs = selected.subList(0, 1); addEntries(trimPattern, listOf(rl("broken") to null)) }.finish(registries, repository = repository)
        assertEquals(registries.syncedData[trimPattern]!![rl("broken")], mapOf("asset_id" to "minecraft:first", "description" to "", "decal" to false))
        assertThrows { collector().apply { addEntries(trimPattern, listOf(rl("a") to null)) }.finish(registries(), repository = repository) }
    }

    fun `registry data packets concatenate`() {
        val registries = registries()
        collector().apply {
            addEntries(trimPattern, listOf(rl("a") to pattern, rl("b") to pattern))
            addEntries(trimPattern, listOf(rl("c") to pattern))
        }.finish(registries)
        val registry = registries.syncedRegistry(trimPattern)!!
        assertEquals((0..2).map { (registry.getOrNull(it) as RegistryItem).identifier }, listOf(rl("a"), rl("b"), rl("c")))
        assertEquals(registry.size, 3)
    }

    fun `chat type ids are only the synchronized entries`() {
        val registries = registries()
        val own = Registry(codec = ChatMessageType).apply { add(1, ChatMessageType(rl("own"), TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.CHAT)) }
        registries.messageType.parent = own
        val decoration = mapOf("translation_key" to "chat.type.text", "parameters" to listOf("sender", "content"))
        collector().apply { addEntries(rl("chat_type"), listOf(rl("say") to mapOf("chat" to decoration, "narration" to decoration))) }.finish(registries)
        assertEquals(registries.messageType.getOrNull(0)?.identifier, rl("say"))
        assertNull(registries.messageType.getOrNull(1))
        assertEquals(registries.messageType.size, 1)
        assertEquals(registries.messageType[rl("own")]?.identifier, rl("own"))
    }

    fun `duplicate registry entries fail`() {
        assertThrows { collector().apply { addEntries(trimPattern, listOf(rl("a") to pattern)); addEntries(trimPattern, listOf(rl("a") to pattern)) }.finish(registries()) }
    }

    private fun failure(collector: SyncedRegistryCollector, repository: KnownPackRepository = KnownPackRepository.EMPTY) =
        runCatching { collector.finish(registries(), repository = repository) }.exceptionOrNull() as RegistryLoadException

    private val RegistryLoadException.errors get() = sections.first { it.title == "Loading info" }["Errors"]!!.split("\n\t\t").drop(1)

    fun `a duplicate stops the load at once`() {
        val error = failure(collector().apply { addEntries(rl("worldgen/biome"), listOf(rl("missing") to null)); addEntries(trimPattern, listOf(rl("b") to pattern, rl("b") to pattern)) })
        assertEquals(error.title, "Network Registry Load")
        assertEquals(error.message, "Adding duplicate key 'ResourceKey[minecraft:trim_pattern / minecraft:b]' to registry")
        assertEquals(error.sections.map { it.title }, listOf("Received Elements and Tags"))
    }

    fun `registry load failures are collected and sorted by path`() {
        val error = failure(collector().apply {
            addEntries(rl("worldgen/biome"), listOf(ResourceLocation("z", "a") to null, ResourceLocation("a", "x") to null, ResourceLocation("a", "a") to null))
            addEntries(rl("damage_type"), listOf(rl("missing") to null))
            addTags(mapOf(enchantment to mapOf(rl("t") to ids()), item to mapOf(rl("a") to ids(0), rl("b") to ids(0)), trimPattern to emptyMap()))
        })
        assertEquals(error.title, "Registry Loading")
        assertEquals(error.message, "Failed to load registries due to errors")
        assertEquals(error.errors, listOf(
            "minecraft:damage_type/minecraft:missing: Failed to find resource minecraft:damage_type/missing.json for element minecraft:missing",
            "minecraft:worldgen/biome/a:a: Failed to find resource a:worldgen/biome/a.json for element a:a",
            "minecraft:worldgen/biome/z:a: Failed to find resource z:worldgen/biome/a.json for element z:a",
            "minecraft:worldgen/biome/a:x: Failed to find resource a:worldgen/biome/x.json for element a:x",
        ))
        val received = error.sections.last()
        assertTrue("\n\t\tminecraft:enchantment: elements=0 tags=1\n" in received["Dynamic Registries"]!!, received["Dynamic Registries"])
        assertTrue("\n\t\tminecraft:wolf_variant: elements=1 tags=0\n\t\tminecraft:worldgen/biome: elements=3 tags=0" in received["Dynamic Registries"]!!, received["Dynamic Registries"])
        assertEquals(received["Static Registries"], "\n\t\tminecraft:item: tags=2")
    }

    fun `empty registries only fail when nothing else did`() {
        fun collector() = SyncedRegistryCollector().apply { for (registry in SyncedRegistries.NON_EMPTY) if (registry != rl("wolf_variant") && registry != rl("pig_variant")) addEntries(registry, listOf(rl("a") to valid(registry))) }
        assertEquals(failure(collector()).errors, listOf("minecraft:root/minecraft:pig_variant: Registry must be non-empty: minecraft:pig_variant", "minecraft:root/minecraft:wolf_variant: Registry must be non-empty: minecraft:wolf_variant"))
        assertEquals(failure(collector().apply { addEntries(rl("worldgen/biome"), listOf(ResourceLocation("a", "x") to null)) }).errors.map { it.substringBefore(": ") }, listOf("minecraft:worldgen/biome/a:x"))
        val order = RegistryLoadErrors().apply {
            entry(rl("worldgen/biome"), rl("a"), "1")
            registry(rl("wolf_variant"), "2")
            entry(rl("damage_type"), rl("a"), "3")
        }
        val sorted = runCatching { order.check { CrashReportSection("Received Elements and Tags") } }.exceptionOrNull() as RegistryLoadException
        assertEquals(sorted.errors, listOf("minecraft:damage_type/minecraft:a: 3", "minecraft:root/minecraft:wolf_variant: 2", "minecraft:worldgen/biome/minecraft:a: 1"))
    }

    fun `entries that can not be read name their source`() {
        val pack = KnownPack("minecraft", "core", "26.4")
        val broken = KnownPackRepository(mapOf(pack to KnownPackSource { _, _ -> throw IllegalStateException("broken") }))
        assertEquals(failure(collector().apply { packs = listOf(pack); addEntries(trimPattern, listOf(rl("x") to null)) }, broken).errors, listOf("minecraft:trim_pattern/minecraft:x: Failed to parse minecraft:x from pack minecraft:core"))
    }

    fun `unknown registries are ignored`() {
        collector().apply { addEntries(rl("unknown"), listOf(rl("a") to emptyMap<String, Any>())) }.finish(registries())
    }

    fun `tag ids out of range are dropped and duplicates kept`() {
        val registry = Registry(codec = SyncedEntry)
        repeat(1000) { registry.add(it, SyncedEntry(rl("e$it"), null)) }
        val tags = SyncedRegistryCollector.build(mapOf(rl("t") to ids(-1, 2, 2, 999999)), registry)
        assertEquals(tags[rl("t")]!!.values.map { it.identifier }, listOf(rl("e2"), rl("e2")))
    }

    fun `item tags keep air`() {
        val items = IT.REGISTRIES.item
        val tags = SyncedRegistryCollector.build(mapOf(rl("t") to ids(0, 1, 0)), ItemRegistry(parent = items))
        assertEquals(tags[rl("t")]!!.values.toList(), listOf(items[rl("air")], items[1], items[rl("air")]))
    }

    fun `non-empty registries`() {
        assertThrows { SyncedRegistryCollector().apply { for (registry in SyncedRegistries.NON_EMPTY) addEntries(registry, if (registry == rl("wolf_variant")) emptyList() else listOf(rl("a") to valid(registry))) }.finish(registries()) }
        collector().apply { addEntries(rl("sulfur_cube_archetype"), emptyList()) }.finish(registries())
    }

    fun `final empty tag maps are skipped when registries are built`() {
        val registries = registries()
        val existing = TagManager(mapOf(item to TagList(mapOf(rl("static") to Tag(listOf<RegistryItem>())))))
        val result = collector().apply {
            addEntries(enchantment, listOf(rl("sharpness") to sharpness))
            addTags(mapOf(enchantment to mapOf(rl("curse") to ids(0)), item to mapOf(rl("t") to ids(0))))
            addTags(mapOf(enchantment to emptyMap(), item to emptyMap()))
        }.finish(registries, existing)
        assertNull(result[enchantment]!![rl("curse")])
        assertTrue(result[item]!![rl("static")] != null)
        assertNull(result[item]!![rl("t")])
        assertNull(result.ids[enchantment]!![rl("curse")])
        assertNull(result.ids[item])
    }

    fun `empty tag maps replace tags on reconfiguration`() {
        val registries = registries()
        val before = collector().apply { addEntries(enchantment, listOf(rl("sharpness") to sharpness)); addTags(mapOf(enchantment to mapOf(rl("curse") to ids(0)))) }.finish(registries)
        assertEquals(before[enchantment]!![rl("curse")]!!.values.size, 1)

        val after = SyncedRegistryCollector().apply {
            addTags(mapOf(enchantment to mapOf(rl("curse") to ids(0))))
            addTags(mapOf(enchantment to emptyMap()))
        }.finish(registries, before)
        assertNull(after[enchantment]!![rl("curse")])
        assertEquals(after.ids[enchantment], emptyMap<ResourceLocation, IntArray>())
        assertThrows { SyncedRegistryCollector().apply { addTags(mapOf(rl("unknown") to emptyMap())) }.finish(registries, before) }
    }

    fun `unknown tag registries fail unless built-in`() {
        assertThrows { collector().apply { addTags(mapOf(rl("unknown") to mapOf(rl("t") to ids(0)))) }.finish(registries()) }
        collector().apply { addTags(mapOf(rl("unknown") to emptyMap())) }.finish(registries())
        collector().apply { addTags(mapOf(rl("point_of_interest_type") to mapOf(rl("t") to ids(0)))) }.finish(registries(), TagManager(), KnownPackRepository.EMPTY, setOf(rl("point_of_interest_type")))
    }

    fun `required entries and tags`() {
        val registries = registries()
        val collector = SyncedRegistryCollector()
        for (registry in SyncedRegistries.NON_EMPTY - SyncedRegistries.REQUIRED_ENTRIES.keys) collector.addEntries(registry, listOf(rl("a") to valid(registry)))
        for ((registry, entries) in SyncedRegistries.REQUIRED_ENTRIES) collector.addEntries(registry, entries.map { it to valid(registry) })
        val tags = collector.finish(registries).with(SyncedRegistries.REQUIRED_TAGS.mapValues { (_, names) -> TagList(names.associateWith { Tag(listOf<RegistryItem>()) }) })
        SyncedRegistryCollector.checkRequired(registries, tags)
        assertThrows { SyncedRegistryCollector.checkRequired(registries, tags.with(mapOf(rl("damage_type") to TagList<RegistryItem>()))) }
        assertThrows { SyncedRegistryCollector.checkRequired(registries(), tags) }

        val received = registries()
        val sent = SyncedRegistryCollector().apply {
            for (registry in SyncedRegistries.NON_EMPTY - SyncedRegistries.REQUIRED_ENTRIES.keys) addEntries(registry, listOf(rl("a") to valid(registry)))
            for ((registry, entries) in SyncedRegistries.REQUIRED_ENTRIES) addEntries(registry, entries.map { it to valid(registry) })
            addTags(SyncedRegistries.REQUIRED_TAGS.mapValues { (_, names) -> names.associateWith { ids() } })
        }.finish(received, TagManager(), KnownPackRepository.EMPTY, SyncedRegistries.REQUIRED_TAGS.keys)
        SyncedRegistryCollector.checkRequired(received, sent)
    }

    fun `dimension type bounds`() {
        val references = SyncedReferences()
        SyncedSchemas.dimensionType(dimension(-64, 384, 384), references)
        SyncedSchemas.dimensionType(dimension(-2032, 4064, 4064), references)
        assertThrows { SyncedSchemas.dimensionType(dimension(-2016, 4064, 4064), references) }
        assertThrows { SyncedSchemas.dimensionType(dimension(-60, 384, 384), references) }
        assertThrows { SyncedSchemas.dimensionType(dimension(0, 256, 257), references) }
    }

    fun `unknown integer providers survive finishing configuration`() {
        val type = rl("dimension_type")
        val registries = registries()
        val unknown = mapOf("type" to "test:light_level", "min_inclusive" to -99, "max_inclusive" to 99, "custom" to listOf(2, 5))
        val weighted = mapOf("type" to "minecraft:weighted_list", "distribution" to listOf(mapOf("data" to unknown, "weight" to 1)))
        val dimension = dimension(-64, 384, 384) + ("infiniburn" to listOf("minecraft:air"))
        val providers = mapOf(rl("overworld") to unknown, rl("nested") to weighted)
        collector().apply {
            addEntries(type, providers.map { (id, provider) -> id to (dimension + ("monster_spawn_light_level" to provider)) })
        }.finish(registries)
        for ((id, provider) in providers) {
            val decoded = registries.syncedData.getValue(type).getValue(id) as Map<*, *>
            assertEquals(decoded["monster_spawn_light_level"], provider)
        }

        val outOfRange = mapOf("type" to "minecraft:uniform", "min_inclusive" to 0, "max_inclusive" to 16)
        repaired("dimension_type", dimension + ("monster_spawn_light_level" to outOfRange), "monster_spawn_light_level" to 0, "height" to 384, "min_y" to -64, "logical_height" to 384)
    }

    fun `plain int providers`() {
        val dimension = dimension(-64, 384, 384) + ("infiniburn" to listOf("minecraft:air"))
        fun light(provider: Any) = finishWith("dimension_type", dimension + ("monster_spawn_light_level" to provider))
        fun range(type: String, min: Int, max: Int, vararg extra: Pair<String, Any>) = mapOf("type" to type, "min_inclusive" to min, "max_inclusive" to max) + extra
        fun list(vararg entries: Pair<Any, Int>) = mapOf("type" to "weighted_list", "distribution" to entries.map { (data, weight) -> mapOf("data" to data, "weight" to weight) })
        for (valid in listOf(
            7, mapOf("type" to "constant", "value" to 15), range("uniform", 0, 7), range("minecraft:biased_to_bottom", 3, 3), range("very_biased_to_bottom", 0, 15),
            range("clamped", 0, 15, "source" to range("uniform", -99, 99)), range("clamped", 0, 15, "source" to mapOf("type" to "test:light_level")),
            range("clamped_normal", 0, 15, "mean" to 1.0f, "deviation" to 2.0f), mapOf("type" to "trapezoid", "min" to 0, "max" to 4, "plateau" to 4), list(1 to 0, range("uniform", 0, 7) to 1),
        )) light(valid)
        for (invalid in listOf(16, range("uniform", 7, 0), range("clamped", 0, 7), list(), list(1 to 0), list(1 to -1, 1 to 1), list(16 to 1))) repaired("dimension_type", dimension + ("monster_spawn_light_level" to invalid), "monster_spawn_light_level" to 0, "height" to 384)
    }

    fun `biome schema`() {
        val biome = mapOf("has_precipitation" to 1.toByte(), "temperature" to 0.8f, "downfall" to 0.4f, "effects" to mapOf("water_color" to 4159204, "grass_color_modifier" to "swamp"))
        SyncedSchemas.biome(biome)
        assertThrows { SyncedSchemas.biome(biome + ("effects" to mapOf("grass_color_modifier" to "swamp"))) }
        assertThrows { SyncedSchemas.biome(biome + ("effects" to mapOf("water_color" to 0, "grass_color_modifier" to "jungle"))) }
        assertThrows { SyncedSchemas.biome(biome - "temperature") }
    }

    fun `timeline keyframes and markers`() {
        val references = SyncedReferences()
        SyncedSchemas.timeline(timeline(24000, listOf(24000)), references)
        assertThrows { SyncedSchemas.timeline(timeline(24000, marker = 24000), references) }
        SyncedSchemas.timeline(timeline(24000, marker = 23999), references)
        assertThrows { SyncedSchemas.timeline(timeline(null, listOf(100, 100, 100)), references) }
        SyncedSchemas.timeline(timeline(null, listOf(50, 100, 100, 100)), references)
        assertThrows { SyncedSchemas.timeline(timeline(null, listOf(50, 100, 100, 100, 100)), references) }
    }

    fun `timeline clocks may be unbound`() {
        val registries = registries()
        collector().apply { addEntries(rl("timeline"), listOf(rl("day") to timeline(24000))) }.finish(registries)
        assertEquals(registries.timelines[rl("day")]!!.clock, rl("overworld"))
        collector().apply {
            addEntries(rl("world_clock"), listOf(rl("overworld") to emptyMap<String, Any>()))
            addEntries(rl("timeline"), listOf(rl("day") to timeline(24000)))
        }.finish(registries)
    }

    fun `colormap index`() {
        val grass = GrassTintCalculator().apply { pixels = IntArray(65536) { it } }
        assertEquals(grass.lookupClamped(0.5f, 0.5f), 49023)
        assertEquals(grass.lookupClamped(0.8f, 0.4f), 44338)
        assertEquals(grass.lookupClamped(2.0f, 0.0f), 65280)
        assertEquals(GrassTintCalculator().apply { pixels = IntArray(10) }.lookupClamped(2.0f, 0.0f), -65281)
        assertEquals(FoliageTintCalculator().apply { pixels = IntArray(10) }.lookupClamped(2.0f, 0.0f), -12012264)
        assertEquals(DryFoliageTintCalculator().apply { pixels = IntArray(10) }.lookupClamped(2.0f, 0.0f), -10732494)
    }

    fun `grass color modifiers`() {
        assertEquals(GrassColorModifiers.DARK_FOREST.modifyColor(0xFF80C040.toInt(), 0, 0), 0xFF547A25.toInt())
        assertEquals(GrassColorModifiers.NONE.modifyColor(0xFF112233.toInt(), 0, 0), 0xFF112233.toInt())
        val colors = HashSet<Int>()
        for (x in 0 until 4000 step 37) {
            val expected = if (BiomeInfoNoise.getValue(x * 0.0225, -x * 0.0225) < -0.1f) 0xFF4C763C.toInt() else 0xFF6A7039.toInt()
            assertEquals(GrassColorModifiers.SWAMP.modifyColor(0xFF112233.toInt(), x, -x), expected)
            assertEquals(GrassColorModifiers.SWAMP.modifyColor(0xFF80C040.toInt(), x, -x), expected)
            colors += expected
        }
        assertEquals(colors.size, 2)
    }

    fun `biome effect colors`() {
        assertEquals(Biome.parseColor(0x3F76E4).rgb, 0x3F76E4)
        assertEquals(Biome.parseColor(0x803F76E4.toInt()).rgb, 0x803F76E4.toInt())
        assertEquals(Biome.parseColor("#3F76E4").rgb, 0xFF3F76E4.toInt())
        assertEquals(Biome.parseColor(listOf(1.0f, 0.5f, 0.0f)).rgb, 0xFFFF7F00.toInt())
    }

    fun `blended block tint`() {
        val sampled = SampledColor()
        repeat(5) { sampled.add(RGBColor(0x102030), 1) }
        repeat(4) { sampled.add(RGBColor(0x204060), 1) }
        assertEquals(sampled.toColor().rgb, 0x172E45)
    }

    private fun colors(component: ChatComponent): List<Any?> = when (component) {
        is BaseComponent -> component.parts.flatMap { colors(it) }
        is TextComponent -> listOf(component.color)
        else -> emptyList()
    }

    fun `enchantment names`() {
        val plain = EnchantmentValues.name("Mending", 1, 1, false)
        assertEquals(plain.message, "Mending")
        assertEquals(colors(plain).toSet(), setOf(ChatColors.GRAY))

        val styled = EnchantmentValues.name(mapOf("text" to "Zap", "color" to "aqua", "bold" to true), 3, 7, true)
        assertTrue(styled.message.startsWith("Zap "))
        assertEquals(colors(styled).toSet(), setOf(ChatColors.AQUA))

        val curse = EnchantmentValues.name("Curse", 1, 3, true)
        assertTrue(curse.message.startsWith("Curse "))
        assertTrue(curse.message.length > "Curse ".length)
        assertEquals(colors(curse).toSet(), setOf(ChatColors.RED))
    }

    fun `enchantment tooltip order`() {
        assertEquals(EnchantmentValues.tooltipOrder(linkedMapOf("a" to 1, "b" to 2, "c" to 3), listOf("c", "x", "b")), listOf("c" to 3, "b" to 2, "a" to 1))
        assertEquals(EnchantmentValues.tooltipOrder(linkedMapOf("a" to 1), null), listOf("a" to 1))
    }

    fun `level-based values`() {
        assertEquals(EnchantmentValues.level(mapOf("type" to "minecraft:fraction", "numerator" to 1.0f, "denominator" to 0.0f), 1), 0.0f)
        assertThrows { EnchantmentValues.level(mapOf("type" to "minecraft:clamped", "value" to 1.0f, "min" to 1.0f, "max" to 1.0f), 1) }
        assertThrows { EnchantmentValues.level(mapOf("type" to "minecraft:constant", "value" to 1.0f), 1) }
        assertThrows { EnchantmentValues.level(mapOf("type" to "constant", "value" to 1.0f), 1) }
        assertEquals(EnchantmentValues.level(mapOf("type" to "minecraft:levels_squared", "added" to 1.0f), 3), 10.0f)
        assertEquals(EnchantmentValues.level(mapOf("type" to "minecraft:lookup", "values" to listOf(1.0f, 2.0f), "fallback" to 7.0f), 3), 7.0f)
    }

    fun `crossbow charge ticks`() {
        val linear = mapOf("type" to "minecraft:add", "value" to mapOf("type" to "minecraft:linear", "base" to -0.25f, "per_level_above_first" to -0.25f))
        val random = Random(0)
        assertEquals(EnchantmentValues.crossbowChargeTicks(listOf(linear to 3), random), 10)
        assertEquals(EnchantmentValues.crossbowChargeTicks(listOf(mapOf("type" to "minecraft:add", "value" to -2.0f) to 1), random), 0)
        assertEquals(EnchantmentValues.crossbowChargeTicks(emptyList(), random), 25)
    }

    fun `instrument use`() {
        assertEquals(InstrumentUse.of(7.0f, 256.0f), InstrumentUse(140, 140, 16.0f, 1.0f))
        assertEquals(InstrumentUse.of(0.0f, 16.0f).cooldown, 0)
    }

    fun `block sound sets`() {
        val place = BlockSoundSet(volume = 0.8f, pitch = 1.2f, placeSound = rl("place")).place()!!
        assertEquals(place.volume, 0.9f, 1.0E-6f)
        assertEquals(place.pitch, 0.96f, 1.0E-6f)
        val set = BlockSoundSet.of(mapOf("hit_sound" to "minecraft:hit", "step_sound" to mapOf("sound_id" to "minecraft:step"), "fall_sound" to "minecraft:fall"))
        assertEquals(set.hit(), BlockSoundSet.BlockSound(rl("hit"), 0.25f, 0.5f))
        assertEquals(set.step(), BlockSoundSet.BlockSound(rl("step"), 0.15f, 1.0f))
        assertEquals(set.mutedStep()!!.volume, 0.05f, 1.0E-6f)
        assertEquals(set.mutedStep()!!.pitch, 0.8f, 1.0E-6f)
        assertEquals(set.fall(), BlockSoundSet.BlockSound(rl("fall"), 0.5f, 0.75f))
        assertNull(BlockSoundSet.EMPTY.place())
        assertFalse(BlockSoundSet.of(null).let { it.step() != null || it.fall() != null || it.hit() != null || it.destroy() != null })
    }

    fun `chat decoration with absent target`() {
        val decoration = TypeProperties("chat.type.team.text", listOf(ChatParameter.TARGET, ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap())
        val arguments = decoration.formatParameters(mapOf(ChatParameter.SENDER to ChatComponent.of("Alex"), ChatParameter.CONTENT to ChatComponent.of("hi")))
        assertEquals(arguments.map { it.message }, listOf("", "Alex", "hi"))
    }

    fun `synchronized registry list`() {
        assertEquals(SyncedRegistries.IDS.size, 34)
        assertEquals(SyncedRegistries.NON_EMPTY.size, 13)
        val registries = registries()
        for (id in SyncedRegistries.IDS) assertTrue(registries.syncedRegistry(id) != null, "$id")
        assertEquals(SyncedRegistries.REQUIRED_ENTRIES[rl("jukebox_song")]!!.size, 23)
        assertEquals(SyncedRegistries.REQUIRED_ENTRIES[rl("dispense_behavior")]!!.size, 26)
        assertEquals(SyncedRegistries.LOGIN_DAMAGE_TYPES.size, 25)
    }

    @Suppress("UNCHECKED_CAST")
    private fun validMap(path: String) = valid(rl(path)) as Map<String, Any>

    fun `variant and damage type schemas`() {
        val references = SyncedReferences()
        SyncedSchemas.decode(rl("wolf_variant"), valid(rl("wolf_variant")), references)
        repaired("wolf_variant", validMap("wolf_variant") - "baby_assets", "assets" to validMap("wolf_variant")["assets"], "baby_assets" to listOf("wild", "tame", "angry").associateWith { "libreblock:unreadable" })
        repaired("cow_variant", validMap("cow_variant") + ("model" to "hot"), "model" to "normal", "asset_id" to "minecraft:a")
        repaired("cat_variant", validMap("cat_variant") - "baby_asset_id", "asset_id" to "minecraft:a", "baby_asset_id" to "libreblock:unreadable")
        SyncedSchemas.decode(rl("cow_sound_variant"), emptyMap<String, Any>(), references)
        repaired("pig_sound_variant", validMap("pig_sound_variant") - "baby_sounds", "baby_sounds" to emptyMap<String, Any>())
        SyncedSchemas.decode(rl("damage_type"), validMap("damage_type") + ("effects" to "freezing"), references)
        repaired("damage_type", validMap("damage_type") + ("scaling" to "sometimes"), "scaling" to "never", "message_id" to "a")
        repaired("damage_type", validMap("damage_type") + ("effects" to "tickling"), "effects" to "hurt", "message_id" to "a")
        repaired("trim_material", validMap("trim_material") - "palette_id", "palette_id" to "libreblock:unreadable", "description" to "a")
        val record = (SyncedSchemas.decode(rl("block_transformer"), listOf(mapOf("block_state_provider" to mapOf("id" to "minecraft:dirt"), "particle" to "sparkle")), references) as List<*>).single() as Map<*, *>
        assertEquals(listOf(record["block_state_provider"], record["particle"]), listOf(mapOf("id" to "minecraft:dirt"), "none"))
        repaired("enchantment", sharpness + ("slots" to listOf("tail")), "slots" to emptyList<String>(), "weight" to 10)
    }

    fun `test instances and environments`() {
        val references = SyncedReferences()
        val instance = mapOf("type" to "minecraft:block_based", "environment" to mapOf("type" to "minecraft:weather", "weather" to "rain"), "structure" to "minecraft:a", "max_ticks" to 1)
        SyncedSchemas.decode(rl("test_instance"), instance + ("padding" to 128), references)
        repaired("test_instance", instance + ("padding" to 129), "padding" to 0, "structure" to "minecraft:a")
        repaired("test_instance", instance + ("max_ticks" to 0), "max_ticks" to 1)
        repaired("test_environment", mapOf("type" to "minecraft:weather", "weather" to "snow"), "type" to "minecraft:all_of")
        repaired("test_environment", mapOf("type" to "minecraft:unknown"), "type" to "minecraft:unknown")
    }

    fun `unbound references only warn when frozen`() {
        kept("enchantment", sharpness + ("exclusive_set" to "minecraft:smite"), "exclusive_set", "weight")
        collector().apply { addEntries(enchantment, listOf(rl("sharpness") to sharpness + ("exclusive_set" to "minecraft:sharpness"))) }.finish(registries())
        kept("enchantment", sharpness + ("exclusive_set" to "#minecraft:exclusive_set/damage"), "exclusive_set", "weight")
        collector().apply {
            addEntries(enchantment, listOf(rl("sharpness") to sharpness + ("exclusive_set" to "#minecraft:exclusive_set/damage")))
            addTags(mapOf(enchantment to mapOf(rl("exclusive_set/damage") to ids(0))))
        }.finish(registries())
        kept("test_environment", mapOf("type" to "minecraft:clock_time", "clock" to "minecraft:overworld", "time" to 0))
        val registries = registries()
        finishWith("block_transformer", listOf(mapOf("block_state_provider" to "minecraft:strip")), registries)
        assertEquals((registries.syncedData[rl("block_transformer")]!![rl("x")] as List<*>).map { (it as Map<*, *>)["block_state_provider"] }, listOf("minecraft:strip"))
    }

    fun `unknown block tags in predicates are allowed and match nothing`() {
        val registries = registries()
        val unknownTag = mapOf("type" to "minecraft:rule_based", "rules" to listOf(mapOf(
            "if_true" to mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:never_sent"), "then" to mapOf("id" to "minecraft:dirt"),
        )))
        collector().apply { addEntries(rl("block_transformer"), listOf(rl("axe") to listOf(mapOf("block_state_provider" to unknownTag)))) }.finish(registries)
        val record = (registries.syncedData[rl("block_transformer")]!![rl("axe")] as List<*>).single() as Map<*, *>
        val provider = record["block_state_provider"] as Map<*, *>
        val predicate = ((provider["rules"] as List<*>).single() as Map<*, *>)["if_true"] as Map<*, *>
        val session = createSession(1)
        val at = BlockPosition(0, 64, 0)
        session.world[at] = session.registries.block[minecraft("stone")]!!.states.default
        assertEquals(BlockPredicates.test(predicate, session.camera.interactions.use.predictions.level, at), false)
    }

    fun `damage type hurt sounds`() {
        val expected = mapOf("hurt" to "hurt", "thorns" to "hurt", "drowning" to "hurt_drown", "burning" to "hurt_on_fire", "poking" to "hurt_sweet_berry_bush", "freezing" to "hurt_freeze")
        for ((effects, sound) in expected) assertEquals(DamageType.deserialize(null, rl("a"), mapOf("effects" to effects)).hurtSound, rl("entity.player.$sound"))
        assertEquals(DamageType.deserialize(null, rl("a"), emptyMap()).hurtSound, rl("entity.player.hurt"))
    }

    fun `water color forms`() {
        for (color in listOf<Any>(0xFFFF7F00.toInt(), "#FF7F00", listOf(1.0f, 0.5f, 0.0f))) {
            assertEquals(Biome.deserialize(null, rl("a"), mapOf("effects" to mapOf("water_color" to color))).waterColor!!.rgb, 0xFFFF7F00.toInt(), "$color")
        }
        assertEquals(Biome.deserialize(null, rl("a"), mapOf("effects" to mapOf("water_color" to 0xFF7F00))).waterColor!!.rgb, 0xFF7F00)
    }

    fun `trim tooltip`() {
        val material = mapOf("palette_id" to "minecraft:gold", "description" to mapOf("text" to "Gold", "color" to "yellow"))
        val pattern = mapOf("asset_id" to "minecraft:coast", "description" to mapOf("text" to "Coast", "color" to "white"))
        val lines = SyncedTooltips.trim(material, pattern, null)
        assertEquals(lines.size, 3)
        assertEquals(colors(lines[0]).toSet(), setOf(ChatColors.GRAY))
        assertEquals(lines[1].message, " Coast")
        assertEquals(colors(lines[1]).last(), ChatColors.YELLOW)
        assertEquals(lines[2].message, " Gold")
        assertEquals(colors(lines[2]).last(), ChatColors.YELLOW)
    }

    fun `trim tooltip keeps pattern style fields the material does not define`() {
        val material = mapOf("text" to "Alloy", "color" to "aqua", "bold" to false)
        val pattern = mapOf("text" to "Wave", "color" to "red", "bold" to true, "italic" to true, "font" to "lb:trim")
        val materialList = listOf(material, " finish")
        val patternList = listOf(pattern, mapOf("text" to " detail", "color" to "white"))
        for ((materialDescription, patternDescription) in listOf(material to pattern, materialList to patternList)) {
            val lines = SyncedTooltips.trim(mapOf("description" to materialDescription), mapOf("description" to patternDescription), null)
            val text = lines[1].getTextAt(2)
            assertEquals(text.color, ChatColors.AQUA)
            assertTrue(FormattingCodes.ITALIC in text.formatting)
            assertFalse(FormattingCodes.BOLD in text.formatting)
            assertEquals(text.font, ResourceLocation.of("lb:trim"))
            if (patternDescription is List<*>) {
                assertEquals(lines[1].message, " Wave detail")
                assertEquals(lines[1].getTextAt(6).color, ChatColors.WHITE)
                assertEquals(lines[2].message, " Alloy finish")
                assertEquals(lines[2].getTextAt(7).color, ChatColors.AQUA)
            }
        }
    }

    private fun tooltip(item: String, registries: Registries, tags: TagManager = TagManager(), vararg components: Pair<String, Any>): List<ChatComponent> {
        val stack = ItemStack(object : Item(rl(item)) {}, components = ItemComponents(added = components.associate { (key, value) -> rl(key) to value }))
        return ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(registries = registries, tags = tags)).drop(1)
    }

    fun `painting tooltip`() {
        val registries = registries()
        SyncedRegistryCollector().apply {
            for (registry in SyncedRegistries.NON_EMPTY - rl("painting_variant")) addEntries(registry, listOf(rl("a") to valid(registry)))
            addEntries(rl("painting_variant"), listOf(
                rl("a") to mapOf("asset_id" to "minecraft:a", "width" to 2, "height" to 4, "title" to mapOf("text" to "Title", "color" to "yellow")),
                rl("b") to mapOf("asset_id" to "minecraft:b", "width" to 1, "height" to 1, "title" to "T", "author" to "A"),
            ))
        }.finish(registries)
        val lines = tooltip("painting", registries, TagManager(), "painting/variant" to Codecs.IdOr<Any?>(0, null))
        assertEquals(lines.size, 2)
        assertEquals(lines[0].message, "Title")
        assertEquals(colors(lines[0]), listOf(ChatColors.YELLOW))
        assertEquals(colors(lines[1]).filterNotNull(), emptyList<Any>())
        assertEquals(tooltip("painting", registries, TagManager(), "painting/variant" to Codecs.IdOr<Any?>(1, null)).map { it.message }.take(2), listOf("T", "A"))
    }

    fun `trim and instrument tooltips from registry ids`() {
        val registries = registries()
        collector().apply {
            addEntries(rl("trim_material"), listOf(rl("gold") to mapOf("palette_id" to "minecraft:gold", "description" to mapOf("text" to "Gold", "color" to "yellow"))))
            addEntries(trimPattern, listOf(rl("coast") to mapOf("asset_id" to "minecraft:coast", "description" to "Coast")))
            addEntries(rl("instrument"), listOf(rl("ponder_goat_horn") to mapOf("sound_event" to "minecraft:ui.button.click", "description" to "Ponder", "use_duration" to 1.0f, "range" to 1.0f)))
        }.finish(registries)
        val trim = tooltip("iron_chestplate", registries, TagManager(), "trim" to mapOf("material" to Codecs.IdOr<Any?>(0, null), "pattern" to Codecs.IdOr<Any?>(0, null)))
        assertEquals(trim.map { it.message }.drop(1), listOf(" Coast", " Gold"))
        assertEquals(colors(trim[1]).last(), ChatColors.YELLOW)
        val horn = tooltip("goat_horn", registries, TagManager(), "instrument" to Codecs.IdOr<Any?>(0, null))
        assertEquals(horn.map { it.message }, listOf("Ponder"))
        assertEquals(colors(horn[0]).toSet(), setOf(ChatColors.GRAY))
    }

    fun `banner pattern tooltip from registry ids`() {
        val registries = registries()
        collector().apply { addEntries(rl("banner_pattern"), listOf(rl("creeper") to mapOf("asset_id" to "minecraft:creeper", "translation_key" to "block.minecraft.banner.creeper"))) }.finish(registries)
        val lines = tooltip("white_banner", registries, TagManager(), "banner_patterns" to listOf(mapOf("pattern" to Codecs.IdOr<Any?>(0, null), "color" to 15)))
        assertEquals(lines.map { it.message }, listOf("block.minecraft.banner.creeper.black"))
        assertEquals(colors(lines[0]).toSet(), setOf(ChatColors.GRAY))
    }

    fun `goat horn uses its synchronized instrument`() {
        val registries = registries()
        collector().apply { addEntries(rl("instrument"), listOf(rl("ponder_goat_horn") to mapOf("sound_event" to "minecraft:item.goat_horn.sound.0", "description" to "a", "use_duration" to 7.0f, "range" to 256.0f))) }.finish(registries)
        val stack = ItemStack(object : Item(rl("goat_horn")) {}, components = ItemComponents(added = mapOf(rl("instrument") to Codecs.IdOr<Any?>(0, null))))
        assertEquals(PerItemPredictions.instrumentInfo(stack, registries), PerItemPredictions.InstrumentInfo(rl("item.goat_horn.sound.0"), 7.0f, 256.0f))
        assertEquals(PerItemPredictions.goatHornDuration(stack, registries), 140)
    }

    fun `crossbow charge and riptide from synchronized enchantments`() {
        val registries = registries()
        val linear = { base: Float, step: Float -> mapOf("type" to "minecraft:add", "value" to mapOf("type" to "minecraft:linear", "base" to base, "per_level_above_first" to step)) }
        collector().apply {
            addEntries(enchantment, listOf(
                rl("quick_charge") to sharpness + ("effects" to mapOf("minecraft:crossbow_charge_time" to linear(-0.25f, -0.25f))),
                rl("riptide") to sharpness + ("effects" to mapOf("minecraft:trident_spin_attack_strength" to linear(1.5f, 0.75f))),
            ))
        }.finish(registries)
        fun stack(item: String, vararg enchantments: Pair<String, Int>) = ItemStack(object : Item(rl(item)) {}, components = ItemComponents(added = mapOf(rl("enchantments") to enchantments.associate { (name, level) -> rl(name) to level })))
        val random = Random(0)
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow", "quick_charge" to 3), random, registries), 10)
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow"), random, registries), 25)
        assertEquals(PerItemPredictions.riptideSpinStrength(stack("trident", "riptide" to 3), registries), 3.0f)
        assertEquals(PerItemPredictions.riptideSpinStrength(stack("trident"), registries), 0.0f)
    }

    private val randomCharge = mapOf("crossbow_charge_time" to mapOf("type" to "remove_binomial", "chance" to 0.5f))

    fun `crossbow pose and item pull draw charge time from the holder`() {
        val session = createSession()
        enchanted(randomCharge, session.registries)
        val player = session.player
        val crossbow = stack("crossbow", "x" to 1)
        player.items.inventory[Hands.MAIN] = crossbow
        player.using = ItemUsing(Hands.MAIN, crossbow, 72000 - 2).apply { tick = 2 }
        val draws = ArrayDeque(listOf(0.25f, 0.75f, 0.75f, 0.75f))
        player.random = object : Random(0) {
            override fun nextFloat() = draws.removeFirst()
        }

        val progress = HumanoidAnimation.crossbowCharge(player)
        assertEquals(draws.size, 2)
        assertEquals(progress, 0.4f)

        val environment = object : ItemModelEnvironment {
            override val registries = session.registries
            override val missing: BakedItemModel get() = error("No baked model needed")
            override fun definition(id: ResourceLocation) = null
        }
        val context = ItemResolveContext(crossbow, DisplayContext.FIRST_PERSON_RIGHT_HAND, null, EntityItemOwner(player), 0, environment)
        assertEquals(ItemRangeProperty.CrossbowPull.get(context), 0.08f)
        assertTrue(draws.isEmpty())

        val bow = stack("bow", "x" to 1)
        player.items.inventory[Hands.MAIN] = bow
        player.using = ItemUsing(Hands.MAIN, bow, 72000 - 2).apply { tick = 2 }
        assertEquals(HumanoidAnimation.crossbowCharge(player), 0.0f)
    }

    fun `crossbow release draws charge time from the player`() {
        val session = createSession()
        enchanted(randomCharge, session.registries)
        val player = session.player
        val crossbow = stack("crossbow", "x" to 1)
        val cooldown = rl("use_cooldown") to mapOf("seconds" to 1.0f)
        val unloaded = crossbow.copy(components = ItemComponents(crossbow.components.added + cooldown))
        val arrow = ItemStackTemplate(session.registries.item.getId(session.registries.item[rl("arrow")]!!), 1, ItemComponents())
        val loaded = unloaded.copy(components = ItemComponents(unloaded.components.added + (rl("charged_projectiles") to listOf(arrow))))
        val draws = ArrayDeque(listOf(0.25f, 0.75f, 0.25f, 0.75f))
        player.random = object : Random(0) {
            override fun nextFloat() = draws.removeFirst()
        }
        val predictions = session.camera.interactions.use.predictions
        player.items.inventory[Hands.MAIN] = unloaded
        player.using = ItemUsing(Hands.MAIN, unloaded, 72000 - 5)
        predictions.release()
        assertEquals(draws.size, 2)
        assertFalse(unloaded in player.items.cooldown)

        player.items.inventory[Hands.MAIN] = loaded
        player.using = ItemUsing(Hands.MAIN, loaded, 72000 - 5)
        predictions.release()
        assertTrue(draws.isEmpty())
        assertTrue(loaded in player.items.cooldown)
    }

    fun `enchantment tooltip from synchronized entries`() {
        val registries = registries()
        val curse = sharpness + mapOf("description" to "Vanishing", "max_level" to 1)
        val tags = collector().apply {
            addEntries(enchantment, listOf(rl("sharpness") to sharpness, rl("vanishing") to curse, rl("mending") to sharpness + mapOf("description" to "Mending", "max_level" to 1)))
            addTags(mapOf(enchantment to mapOf(rl("curse") to ids(1), rl("tooltip_order") to ids(2, 0))))
        }.finish(registries)
        val lines = tooltip("book", registries, tags, "enchantments" to linkedMapOf(rl("vanishing") to 1, rl("sharpness") to 2, rl("mending") to 1))
        assertEquals(lines.map { it.message.substringBefore(' ') }, listOf("Mending", "Sharpness", "Vanishing"))
        assertEquals(lines[0].message, "Mending")
        assertTrue(lines[1].message.length > "Sharpness ".length)
        assertEquals(lines[2].message, "Vanishing")
        assertEquals(colors(lines[2]).toSet(), setOf(ChatColors.RED))
        assertEquals(colors(lines[0]).toSet(), setOf(ChatColors.GRAY))
    }

    fun `level zero enchantments appear only outside the tooltip order tag`() {
        val registries = registries()
        val tags = collector().apply {
            addEntries(enchantment, listOf(rl("sharpness") to sharpness, rl("test") to (sharpness + ("description" to "Test Enchantment"))))
            addTags(mapOf(enchantment to mapOf(rl("tooltip_order") to ids(0))))
        }.finish(registries)
        for (component in listOf("stored_enchantments", "enchantments")) {
            val lines = tooltip("book", registries, tags, component to linkedMapOf(0 to 0, 1 to 0))
            assertEquals(lines.map { it.message }, listOf("Test Enchantment enchantment.level.0"), component)
        }
    }

    fun `custom enchantment keeps its colour on the numeral and shows its attributes`() {
        val registries = registries()
        val speed = mapOf("id" to "lb:zap", "attribute" to "minecraft:movement_speed", "amount" to mapOf("type" to "minecraft:linear", "base" to 0.1f, "per_level_above_first" to 0.05f), "operation" to "add_multiplied_total")
        val zap = sharpness + mapOf("description" to mapOf("text" to "Zap", "color" to "aqua"), "max_level" to 7, "effects" to mapOf("minecraft:attributes" to listOf(speed)))
        collector().apply { addEntries(enchantment, listOf(rl("zap") to zap)) }.finish(registries)
        val lines = tooltip("book", registries, TagManager(), "enchantments" to linkedMapOf(rl("zap") to 3))
        assertTrue(lines[0].message.startsWith("Zap "))
        assertEquals(colors(lines[0]).toSet(), setOf(ChatColors.AQUA))
        assertEquals(lines.last().message, "attribute.modifier.plus.2(20, attribute.name.movement_speed)")

        val offhand = sharpness + mapOf("slots" to listOf("offhand"), "effects" to mapOf("minecraft:attributes" to listOf(speed)))
        collector().apply { addEntries(enchantment, listOf(rl("zap") to offhand)) }.finish(registries)
        val other = tooltip("book", registries, TagManager(), "enchantments" to linkedMapOf(rl("zap") to 3))
        assertEquals(other.last().message, "attribute.modifier.plus.2(20, attribute.name.movement_speed)")
        assertTrue(other.any { it.message == "item.modifiers.offhand" })
        assertTrue(other.none { it.message == "item.modifiers.mainhand" })
    }

    fun `synchronized holders`() {
        val registries = registries()
        collector().apply {
            addEntries(rl("instrument"), listOf(rl("ponder_goat_horn") to valid(rl("instrument"))))
            addEntries(rl("block_sound_set"), listOf(rl("stone") to mapOf("volume" to 0.8f, "pitch" to 1.2f, "place_sound" to mapOf("sound_id" to "minecraft:place"))))
        }.finish(registries)
        val instrument = rl("instrument")
        assertEquals(SyncedData.entry(registries, instrument, Codecs.IdOr(0, null))!!["range"], 1.0f)
        assertEquals(SyncedData.entry(registries, instrument, rl("ponder_goat_horn"))!!["range"], 1.0f)
        assertEquals(SyncedData.entry(registries, instrument, Codecs.IdOr(-1, mapOf("range" to 2.0f)))!!["range"], 2.0f)
        assertNull(SyncedData.entry(registries, instrument, Codecs.IdOr(5, null)))
        assertEquals(SyncedData.sound(registries, mapOf("sound_id" to "minecraft:x")), rl("x"))
        assertEquals(SyncedData.sound(registries, "minecraft:y"), rl("y"))
        val place = BlockSoundSet.of(registries, rl("stone")).place()!!
        assertEquals(place.sound, rl("place"))
        assertEquals(place.volume, 0.9f, 1.0E-6f)
        assertEquals(place.pitch, 0.96f, 1.0E-6f)
        assertEquals(BlockSoundSet.of(registries, rl("missing")), BlockSoundSet.EMPTY)
    }


    fun `decoded registry data materializes defaults and drops ignored fields`() {
        val registries = registries()
        collector().apply {
            addEntries(trimPattern, listOf(rl("b") to pattern))
            addEntries(rl("wolf_variant"), listOf(rl("b") to (validMap("wolf_variant") + ("spawn_conditions" to listOf(mapOf("a" to 1))))))
            addEntries(rl("damage_type"), listOf(rl("b") to valid(rl("damage_type"))))
            addEntries(rl("test_instance"), listOf(rl("always_pass") to mapOf(
                "type" to "minecraft:block_based",
                "environment" to mapOf("type" to "minecraft:weather", "weather" to "rain"),
                "structure" to "minecraft:a", "max_ticks" to 1,
            )))
        }.finish(registries)
        assertEquals(registries.syncedData[trimPattern]!![rl("b")], mapOf("asset_id" to "minecraft:a", "description" to "a", "decal" to false))
        val wolf = registries.syncedData[rl("wolf_variant")]!![rl("b")] as Map<*, *>
        assertFalse("spawn_conditions" in wolf)
        assertEquals(wolf["assets"], mapOf("wild" to "minecraft:a", "tame" to "minecraft:a", "angry" to "minecraft:a"))
        val damage = registries.syncedData[rl("damage_type")]!![rl("b")] as Map<*, *>
        assertEquals(listOf(damage["effects"], damage["death_message_type"]), listOf("hurt", "default"))
        val instance = registries.syncedData[rl("test_instance")]!![rl("always_pass")] as Map<*, *>
        assertEquals(listOf(instance["dimension"], instance["rotation"], instance["padding"], instance["required"], instance["manual_only"], instance["max_attempts"], instance["required_successes"], instance["sky_access"]),
            listOf("minecraft:overworld", "none", 0, true, false, 1, 1, false))

        val biome = SyncedSchemas.decode(rl("worldgen/biome"), mapOf(
            "has_precipitation" to true, "temperature" to 0.8f, "downfall" to 0.4f,
            "generation_settings" to mapOf("a" to 1),
            "effects" to mapOf("water_color" to 0x3f76e4, "unknown" to 1),
        )) as Map<*, *>
        assertEquals(listOf(biome["temperature_modifier"], biome["attributes"], (biome["effects"] as Map<*, *>)["grass_color_modifier"], "generation_settings" in biome), listOf("none", emptyMap<String, Any>(), "none", false))
        val record = (SyncedSchemas.decode(rl("block_transformer"), listOf(mapOf("block_state_provider" to mapOf("id" to "minecraft:dirt")))) as List<*>).single() as Map<*, *>
        assertEquals(listOf(record["particle"], record["disallowed_faces"], record["drop_strategy"], record["transform_type"], record["update_from_neighbors"], record["consume_on_use"], record["item_damage_per_use"]),
            listOf("none", emptyList<Any>(), "from_middle", "single_block", true, true, 0))
        val provider = SyncedSchemas.decode(rl("worldgen/block_state_provider"), mapOf(
            "type" to "minecraft:noise", "seed" to 1, "scale" to 1.0f, "states" to listOf("minecraft:dirt"), "noise" to mapOf("base_octave" to 0),
        )) as Map<*, *>
        val noise = provider["noise"] as Map<*, *>
        assertEquals(listOf(noise["base_amplitude"], noise["base_octave"], noise["octave_count"], noise["normalize"], noise["amplitude_modifiers"]), listOf(1.0, 0, 1, true, emptyList<Any>()))
        val dispense = (SyncedSchemas.decode(rl("dispense_behavior"), listOf(mapOf(
            "type" to "minecraft:shoot_projectile", "offset" to listOf(0.0, 0.0, 0.0), "scale" to 1.0, "uncertainty" to 1.0f, "power" to 1.0f,
            "sound" to mapOf("sound" to "minecraft:ui.button.click", "volume" to mapOf("type" to "minecraft:constant", "value" to 1.5f), "pitch" to mapOf("type" to "minecraft:constant", "value" to 0.5f)),
        ))) as List<*>).single() as Map<*, *>
        val sound = dispense["sound"] as Map<*, *>
        assertEquals(listOf(sound["volume"], sound["pitch"]), listOf(1.5f, 0.5f))
    }

    fun `provider block states resolve defaults and drop unknown properties`() {
        val provider = rl("worldgen/block_state_provider")
        val defaultLog = mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "y"))
        assertEquals(SyncedSchemas.decode(provider, mapOf("id" to "minecraft:oak_log", "properties" to "axis=x")), defaultLog)
        assertEquals(SyncedSchemas.decode(provider, mapOf("id" to "minecraft:oak_log", "properties" to listOf("x"))), defaultLog)
        assertEquals(SyncedSchemas.decode(provider, mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to 1, "unknown" to "x"))), defaultLog)
        assertEquals(SyncedSchemas.decode(provider, mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "bad"))), defaultLog)
        assertEquals(SyncedSchemas.decode(provider, mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "x", "unknown" to "x"))),
            mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "x")))
        assertEquals(SyncedSchemas.decode(provider, mapOf("id" to "minecraft:stone", "properties" to mapOf("x" to "y"))), mapOf("id" to "minecraft:stone"))

        fun simple(state: Any?) = SyncedSchemas.decode(provider, mapOf("type" to "minecraft:simple", "state" to state)) as Map<*, *>
        assertEquals(simple(mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to 1, "unknown" to "x")))["state"], "minecraft:oak_log")
        assertEquals(simple(mapOf("id" to "minecraft:oak_sign", "properties" to mapOf("rotation" to "3", "extra" to "1")))["state"],
            mapOf("id" to "minecraft:oak_sign", "properties" to mapOf("rotation" to "3", "waterlogged" to "false")))
        assertEquals(simple(mapOf("id" to "minecraft:oak_sign", "properties" to mapOf("rotation" to "bad")))["state"], "minecraft:oak_sign")

        val weighted = SyncedSchemas.decode(provider, mapOf("type" to "minecraft:weighted", "entries" to listOf(
            mapOf("data" to mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "x")), "weight" to 1),
            mapOf("data" to mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "y")), "weight" to 1),
        ))) as Map<*, *>
        assertEquals((weighted["entries"] as List<*>).map { (it as Map<*, *>)["data"] }, listOf(
            mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "x")),
            "minecraft:oak_log",
        ))
    }

    fun `environment attributes validate non-syncable entries and timeline schemas`() {
        val biome = mapOf(
            "has_precipitation" to true, "temperature" to 0.8f, "downfall" to 0.4f, "effects" to mapOf("water_color" to 0x3f76e4),
            "attributes" to mapOf("minecraft:gameplay/fast_lava" to true, "minecraft:gameplay/piglins_zombify" to false, "minecraft:gameplay/bees_stay_in_hive" to true),
        )
        val decoded = SyncedSchemas.decode(rl("worldgen/biome"), biome) as Map<*, *>
        assertEquals((decoded["attributes"] as Map<*, *>).keys, setOf("minecraft:gameplay/fast_lava", "minecraft:gameplay/piglins_zombify"))
        repaired("worldgen/biome", biome + ("attributes" to mapOf("minecraft:gameplay/bees_stay_in_hive" to "true")), "attributes" to emptyMap<String, Any>(), "temperature" to 0.8f)
        repaired("worldgen/biome", biome + ("attributes" to mapOf("minecraft:visual/unknown" to 1.0f)), "attributes" to emptyMap<String, Any>())
        repaired("worldgen/biome", biome + ("attributes" to mapOf("minecraft:visual/star_brightness" to 2.0f)), "attributes" to emptyMap<String, Any>())

        val dimension = dimension(-64, 384, 384) + mapOf(
            "attributes" to mapOf("minecraft:gameplay/fast_lava" to true, "minecraft:gameplay/bed_rule" to "any", "minecraft:gameplay/straw_bed_rule" to "any"),
            "timelines" to emptyList<String>(),
        )
        val dim = SyncedSchemas.decode(rl("dimension_type"), dimension) as Map<*, *>
        assertEquals(listOf(dim["has_fixed_time"], dim["skybox"], dim["cardinal_light"], (dim["attributes"] as Map<*, *>).keys), listOf(false, "overworld", "default", setOf("minecraft:gameplay/fast_lava")))
        repaired("dimension_type", dimension + ("attributes" to mapOf("minecraft:gameplay/bed_rule" to 5)), "attributes" to emptyMap<String, Any>(), "height" to 384)
        repaired("dimension_type", dimension + ("attributes" to mapOf("minecraft:gameplay/straw_bed_rule" to 5)), "attributes" to emptyMap<String, Any>())
        val objectRules = mapOf("minecraft:gameplay/bed_rule" to emptyMap<String, Any>(), "minecraft:gameplay/straw_bed_rule" to emptyMap<String, Any>())
        val dimWithObjectRules = SyncedSchemas.decode(rl("dimension_type"), dimension + ("attributes" to (objectRules + ("minecraft:gameplay/fast_lava" to true)))) as Map<*, *>
        assertEquals(dimWithObjectRules["attributes"], mapOf("minecraft:gameplay/fast_lava" to true))
        val rule = mapOf("can_sleep" to "always", "can_set_spawn" to "never")
        SyncedSchemas.decode(rl("dimension_type"), dimension + ("attributes" to mapOf("minecraft:gameplay/bed_rule" to rule, "minecraft:gameplay/straw_bed_rule" to mapOf("modifier" to "override", "argument" to rule))))

        val timeline = mapOf(
            "clock" to "minecraft:the_end", "period_ticks" to 10,
            "tracks" to mapOf(
                "minecraft:visual/cloud_height" to mapOf(
                    "modifier" to "add", "ease" to "in_out_back",
                    "keyframes" to listOf(mapOf("ticks" to 0, "value" to 100.0f), mapOf("ticks" to 10, "value" to 200.0f)),
                ),
                "minecraft:gameplay/bees_stay_in_hive" to mapOf("keyframes" to listOf(mapOf("ticks" to 0, "value" to true))),
            ),
            "time_markers" to mapOf("minecraft:noon" to 9),
        )
        val decodedTimeline = SyncedSchemas.decode(rl("timeline"), timeline) as Map<*, *>
        val tracks = decodedTimeline["tracks"] as Map<*, *>
        assertEquals(tracks.keys, setOf("minecraft:visual/cloud_height"))
        val track = tracks["minecraft:visual/cloud_height"] as Map<*, *>
        assertEquals(listOf(track["modifier"], track["ease"]), listOf("add", "in_out_back"))
        assertEquals(decodedTimeline["time_markers"], mapOf("minecraft:noon" to mapOf("ticks" to 9, "show_in_commands" to false)))
        val parsed = Timelines.decode(rl("custom"), decodedTimeline)
        assertEquals(listOf(parsed.clock, parsed.period, parsed.tracks.size), listOf(rl("the_end"), 10, 1))
        fun invalid(change: Map<String, Any?>) = repaired("timeline", timeline + change, "clock" to "minecraft:the_end", "period_ticks" to 10, change.keys.single() to emptyMap<String, Any>())
        invalid(mapOf("tracks" to mapOf("minecraft:visual/cloud_height" to mapOf("ease" to "unknown", "keyframes" to listOf(mapOf("ticks" to 0, "value" to 1.0f))))))
        invalid(mapOf("tracks" to mapOf("minecraft:visual/cloud_height" to mapOf("ease" to mapOf("cubic_bezier" to listOf(1.5f, 0.0f, 0.0f, 1.0f)), "keyframes" to listOf(mapOf("ticks" to 0, "value" to 1.0f))))))
        invalid(mapOf("tracks" to mapOf("minecraft:gameplay/bees_stay_in_hive" to mapOf("modifier" to "add", "keyframes" to listOf(mapOf("ticks" to 0, "value" to true))))))
        invalid(mapOf("tracks" to mapOf("minecraft:visual/cloud_height" to mapOf("keyframes" to listOf(mapOf("ticks" to 10, "value" to 1.0f), mapOf("ticks" to 0, "value" to 2.0f))))))
        invalid(mapOf("tracks" to mapOf("minecraft:visual/cloud_height" to mapOf("keyframes" to listOf(mapOf("ticks" to -1, "value" to 1.0f))))))
        invalid(mapOf("tracks" to mapOf("minecraft:visual/cloud_height" to mapOf("keyframes" to listOf(mapOf("ticks" to 11, "value" to 1.0f))))))
        invalid(mapOf("tracks" to mapOf("minecraft:gameplay/bees_stay_in_hive" to mapOf("keyframes" to listOf(mapOf("ticks" to 0, "value" to "yes"))))))
        invalid(mapOf("tracks" to listOf(1)))
        invalid(mapOf("time_markers" to listOf(1)))
    }

    fun `a timeline keeps its period when a track or marker sent before it exceeds it`() {
        fun track(ticks: Int) = mapOf("keyframes" to listOf(mapOf("ticks" to 0, "value" to 1.0f), mapOf("ticks" to ticks, "value" to 2.0f)))
        val timeline = linkedMapOf(
            "tracks" to mapOf("minecraft:visual/cloud_height" to track(11), "minecraft:visual/star_brightness" to track(10).let { it + ("keyframes" to (it["keyframes"] as List<*>).take(1)) }),
            "time_markers" to mapOf("minecraft:noon" to 9, "minecraft:dusk" to 10), "period_ticks" to 10, "clock" to "minecraft:the_end",
        )
        assertEquals(timeline.keys.first(), "tracks")
        val entry = SyncedSchemas.decode(rl("timeline"), timeline) as Map<*, *>
        assertEquals(listOf(entry["period_ticks"], entry["clock"]), listOf(10, "minecraft:the_end"))
        assertEquals((entry["tracks"] as Map<*, *>).keys, setOf("minecraft:visual/star_brightness"))
        assertEquals((entry["time_markers"] as Map<*, *>).keys, setOf("minecraft:noon"))
        assertEquals(Timelines.decode(rl("custom"), entry).period, 10)
    }

    fun `unreadable trident sounds keep the places of the other levels`() {
        val sounds = listOf(5, "minecraft:item.trident.riptide_2", mapOf("range" to 1.0f), "minecraft:item.trident.riptide_3")
        kept("enchantment", sharpness + ("effects" to mapOf("minecraft:trident_sound" to sounds)), "effects", "weight")
    }

    fun `dimension timelines resolve server entries and tags`() {
        val registries = registries()
        collector().apply {
            addEntries(rl("world_clock"), listOf(rl("overworld") to emptyMap<String, Any>()))
            addEntries(rl("timeline"), listOf(rl("custom") to mapOf(
                "clock" to "minecraft:overworld", "period_ticks" to 10,
                "tracks" to mapOf("minecraft:visual/cloud_height" to mapOf("keyframes" to listOf(mapOf("ticks" to 0, "value" to 100.0f), mapOf("ticks" to 10, "value" to 200.0f)))),
            )))
            addEntries(rl("dimension_type"), listOf(rl("overworld") to (dimension(-64, 384, 384) + mapOf(
                "infiniburn" to listOf("minecraft:air"), "timelines" to "#minecraft:test_timeline", "default_clock" to "minecraft:overworld",
            ))))
            addTags(mapOf(rl("timeline") to mapOf(rl("test_timeline") to ids(0))))
        }.finish(registries)
        assertEquals(registries.timelines.keys, setOf(rl("custom")))
        assertEquals(registries.timelines[rl("custom")]!!.clock, rl("overworld"))
        assertEquals(registries.timelineTags[rl("test_timeline")], listOf(rl("custom")))
        @Suppress("UNCHECKED_CAST")
        val data = registries.syncedData[rl("dimension_type")]!![rl("overworld")] as Map<String, Any>
        val environment = DimensionProperties.deserialize(rl("overworld"), data, registries).environment
        assertEquals(environment.timelines.map { it.identifier }, listOf(rl("custom")))
        val input = EnvironmentInput(DimensionEnvironment(timelines = environment.timelines), rl("overworld"), true, { _, _, _ -> null }, emptySet(), 0L, clocks = { if (it == rl("overworld")) 9L else 0L })
        assertEquals(190.0f, Environment.evaluate(EnvironmentAttributes.CLOUD_HEIGHT, input, Vec3d(0.5, 64.0, 0.5)))
    }

    fun `dimension timelines follow timeline tags changed by reconfiguration and play`() {
        val registries = registries()
        val tags = collector().apply {
            addEntries(rl("world_clock"), listOf(rl("overworld") to emptyMap<String, Any>()))
            addEntries(rl("timeline"), listOf(rl("first") to timeline(10), rl("second") to timeline(10)))
            addEntries(rl("dimension_type"), listOf(rl("overworld") to (dimension(-64, 384, 384) + mapOf("infiniburn" to listOf("minecraft:air"), "timelines" to "#minecraft:t"))))
            addTags(mapOf(rl("timeline") to mapOf(rl("t") to ids(0), rl("old") to ids(0))))
        }.finish(registries)
        fun timelines() = registries.dimension[rl("overworld")]!!.properties.environment.timelines.map { it.identifier }
        assertEquals(timelines(), listOf(rl("first")))
        val dimension = registries.dimension[rl("overworld")]

        SyncedRegistryCollector().apply { addTags(mapOf(rl("timeline") to mapOf(rl("t") to ids(1, 0)))) }.finish(registries, tags)
        assertSame(registries.dimension[rl("overworld")], dimension)
        assertEquals(timelines(), listOf(rl("second"), rl("first")))
        assertEquals(registries.timelineTags.keys, setOf(rl("t")))

        SyncedRegistryCollector.bindTimelineTags(registries, mapOf(rl("timeline") to mapOf(rl("u") to ids(0))))
        assertEquals(timelines(), emptyList<ResourceLocation>())
    }

    fun `sound holders decode and drop numeric house ids`() {
        val registries = registries()
        finishWith("block_sound_set", mapOf("place_sound" to mapOf("sound_id" to "minecraft:custom.bell", "range" to "bad")), registries)
        val data = registries.syncedData[rl("block_sound_set")]!![rl("x")] as Map<*, *>
        assertEquals(data["place_sound"], mapOf("sound_id" to "minecraft:custom.bell"))
        finishWith("block_sound_set", mapOf("hit_sound" to mapOf("sound_id" to "minecraft:custom.bell", "range" to -0.0f)), registries)
        val sound = (registries.syncedData[rl("block_sound_set")]!![rl("x")] as Map<*, *>)["hit_sound"] as Map<*, *>
        assertEquals((sound["range"] as Float).toRawBits(), 0)
        repaired("block_sound_set", mapOf("place_sound" to mapOf("sound_id" to 5), "volume" to 2.0f), "place_sound" to null, "volume" to 2.0f)
        repaired("block_sound_set", mapOf("place_sound" to mapOf("range" to 1.0f)), "place_sound" to null)
        kept("block_sound_set", mapOf("place_sound" to "minecraft:block.does_not_exist"), "place_sound")
        assertNull(SyncedData.sound(registries, mapOf("sound_id" to 5)))
        assertNull(SyncedData.sound(registries, 5))
        assertNull(BlockSoundSet.of(mapOf("place_sound" to mapOf("sound_id" to 5))).place())
        val song = mapOf("description" to "a", "length_in_seconds" to 1.0f, "comparator_output" to 0)
        assertThrows { JukeboxSong.deserialize(null, rl("a"), song + ("sound_event" to mapOf("sound_id" to 5))) }
        assertThrows { JukeboxSong.deserialize(null, rl("a"), song + ("sound_event" to 5)) }
    }

    fun `enchantment effect components and loot conditions validate`() {
        fun valid(effects: Map<String, Any>) = SyncedSchemas.decode(rl("enchantment"), sharpness + ("effects" to effects), SyncedReferences())
        fun invalid(effects: Map<String, Any>) = repaired("enchantment", sharpness + ("effects" to effects), "weight" to 10, "effects" to effects.mapValues { emptyList<Any>() })
        val simpleValue = mapOf("type" to "minecraft:add", "value" to 1.0f)
        valid(mapOf(
            "minecraft:damage" to listOf(mapOf("effect" to simpleValue, "requirements" to mapOf("type" to "minecraft:all_of", "terms" to listOf(
                mapOf("type" to "minecraft:weather_check", "raining" to true),
                mapOf("type" to "minecraft:inverted", "term" to mapOf("type" to "minecraft:weather_check", "thundering" to false)),
                mapOf("type" to "minecraft:entity_properties", "entity" to "this", "predicate" to mapOf("minecraft:flags" to mapOf("is_on_ground" to true))),
                mapOf("type" to "minecraft:damage_source_properties", "predicate" to mapOf("is_direct" to true, "tags" to listOf(mapOf("id" to "#minecraft:is_fire", "expected" to true)))),
                mapOf("type" to "minecraft:match_tool", "predicate" to mapOf("items" to "minecraft:stone")),
                mapOf("type" to "minecraft:location_check", "predicate" to mapOf("block" to mapOf("blocks" to "#minecraft:logs"), "can_see_sky" to true)),
                mapOf("type" to "minecraft:random_chance", "chance" to mapOf("type" to "minecraft:enchantment_level", "amount" to 0.1f)),
                mapOf("type" to "minecraft:enchantment_active_check", "active" to true),
            )))),
            "minecraft:crossbow_charge_time" to simpleValue,
            "minecraft:trident_spin_attack_strength" to mapOf("type" to "minecraft:multiply", "factor" to 2.0f),
            "minecraft:crossbow_charging_sounds" to listOf(mapOf("start" to "minecraft:ui.button.click", "end" to "minecraft:ui.button.click")),
            "minecraft:trident_sound" to listOf("minecraft:ui.button.click"),
            "minecraft:prevent_armor_change" to emptyMap<String, Any>(),
            "minecraft:prevent_equipment_drop" to emptyMap<String, Any>(),
            "minecraft:mob_experience" to simpleValue,
            "minecraft:damage_immunity" to listOf(mapOf("effect" to emptyMap<String, Any>()), mapOf("effect" to mapOf("type" to "minecraft:ignite", "duration" to 1.0f), "requirements" to mapOf("type" to "minecraft:weather_check", "raining" to false))),
            "minecraft:post_attack" to listOf(mapOf("enchanted" to "attacker", "affected" to "victim", "effect" to mapOf("type" to "minecraft:all_of", "effects" to listOf(
                mapOf("type" to "minecraft:apply_mob_effect", "to_apply" to "minecraft:slowness", "min_duration" to 0.0f, "max_duration" to 1.0f, "min_amplifier" to 1.0f, "max_amplifier" to 2.0f),
                mapOf("type" to "minecraft:summon_entity", "entity" to "minecraft:pig"),
                mapOf("type" to "minecraft:play_sound", "sound" to listOf("minecraft:ui.button.click"), "volume" to mapOf("type" to "minecraft:uniform", "min_inclusive" to 0.5f, "max_exclusive" to 1.0f), "pitch" to 1.0f),
                mapOf("type" to "minecraft:attribute", "id" to "minecraft:a", "attribute" to "minecraft:movement_speed", "amount" to 1.0f, "operation" to "add_value"),
                mapOf("type" to "minecraft:change_item_damage", "amount" to 1.0f),
                mapOf("type" to "minecraft:apply_exhaustion", "amount" to 1.0f),
                mapOf("type" to "minecraft:damage_entity", "damage_type" to "minecraft:thorns", "min_damage" to 1.0f, "max_damage" to 2.0f),
                mapOf("type" to "minecraft:apply_impulse", "direction" to listOf(0.0f, 0.0f, 1.0f), "coordinate_scale" to listOf(1.0f, 0.0f, 1.0f), "magnitude" to 1.0f),
                mapOf("type" to "minecraft:explode", "block_interaction" to "trigger", "immune_blocks" to "#minecraft:blocks_wind_charge_explosions", "knockback_multiplier" to 1.0f, "radius" to 1.0f,
                    "small_particle" to mapOf("type" to "minecraft:soul"), "large_particle" to mapOf("type" to "minecraft:soul"), "sound" to "minecraft:ui.button.click"),
                mapOf("type" to "minecraft:replace_disk", "block_state" to mapOf("id" to "minecraft:stone"), "radius" to 1.0f, "height" to 1.0f, "offset" to listOf(0, -1, 0), "predicate" to mapOf("type" to "minecraft:true")),
            )))),
            "minecraft:tick" to listOf(mapOf("effect" to mapOf(
                "type" to "minecraft:spawn_particles", "particle" to mapOf("type" to "minecraft:soul"),
                "horizontal_position" to mapOf("type" to "in_bounding_box"), "vertical_position" to mapOf("type" to "entity_position", "offset" to 0.1f),
                "horizontal_velocity" to mapOf("movement_scale" to -0.2f), "vertical_velocity" to mapOf("base" to 0.1f), "speed" to 1.0f,
            ))),
        ))
        repaired("enchantment", sharpness + ("effects" to mapOf("minecraft:unknown" to 5)), "effects" to mapOf("minecraft:unknown" to 5))
        invalid(mapOf("minecraft:damage" to listOf(mapOf("requirements" to mapOf("type" to "minecraft:weather_check", "raining" to true)))))
        valid(mapOf("minecraft:damage" to listOf(mapOf("effect" to simpleValue, "requirements" to mapOf("type" to "minecraft:nope")))))
        invalid(mapOf("minecraft:damage" to listOf(mapOf("effect" to simpleValue, "requirements" to mapOf("type" to "Not An Id")))))
        valid(mapOf("minecraft:damage" to listOf(mapOf("effect" to mapOf("type" to "minecraft:unknown")))))
        invalid(mapOf("minecraft:damage" to listOf(mapOf("effect" to mapOf("type" to "minecraft:add", "value" to mapOf("type" to "minecraft:linear", "base" to 1.0f))))))
        invalid(mapOf("minecraft:post_attack" to listOf(mapOf("effect" to mapOf("type" to "minecraft:ignite")))))
        invalid(mapOf("minecraft:post_attack" to listOf(mapOf("effect" to mapOf("type" to "minecraft:play_sound", "sound" to "minecraft:ui.button.click", "volume" to mapOf("type" to "minecraft:uniform", "min_inclusive" to 1.0f), "pitch" to 1.0f)))))
        invalid(mapOf("minecraft:post_attack" to listOf(mapOf("effect" to mapOf("type" to "minecraft:attribute", "id" to "minecraft:a", "attribute" to "minecraft:movement_speed", "amount" to 1.0f, "operation" to "bad")))))
        valid(mapOf("minecraft:post_attack" to listOf(mapOf("effect" to mapOf("type" to "minecraft:explode", "block_interaction" to "other", "radius" to 1.0f)))))
        invalid(mapOf("minecraft:post_attack" to listOf(mapOf("effect" to mapOf("type" to "minecraft:explode", "knockback_multiplier" to 1.0f, "radius" to 1.0f)))))
        invalid(mapOf("minecraft:post_attack" to listOf(mapOf("effect" to mapOf("type" to "minecraft:spawn_particles", "particle" to mapOf("type" to "minecraft:soul"), "horizontal_position" to emptyMap<String, Any>(), "vertical_position" to emptyMap<String, Any>(), "horizontal_velocity" to emptyMap<String, Any>(), "vertical_velocity" to emptyMap<String, Any>(), "speed" to 1.0f)))))
        valid(mapOf("minecraft:location_changed" to listOf(mapOf("effect" to mapOf("type" to "minecraft:replace_disk", "block_state" to mapOf("id" to "minecraft:stone"), "radius" to 1.0f, "height" to 1.0f, "predicate" to mapOf("type" to "minecraft:true"))))))
        valid(mapOf("minecraft:mob_experience" to listOf(mapOf("effect" to simpleValue))))
        valid(mapOf("minecraft:crossbow_charging_sounds" to listOf(emptyMap<String, Any>(), mapOf("mid" to "minecraft:ui.button.click"))))
        valid(mapOf("minecraft:crossbow_charging_sounds" to listOf(mapOf("mid" to 5))))
        repaired("enchantment", sharpness + ("effects" to mapOf("minecraft:crossbow_charging_sounds" to listOf(mapOf("start" to 5)))), "effects" to mapOf("minecraft:crossbow_charging_sounds" to listOf(emptyMap<String, Any>())))
        fun tick(vararg effect: Pair<String, Any>) = mapOf("minecraft:tick" to listOf(mapOf("effect" to effect.toMap())))
        valid(tick("type" to "minecraft:replace_disk", "block_state" to "test:provider", "radius" to 1.0f, "height" to 1.0f))
        valid(tick("type" to "minecraft:replace_block", "block_state" to mapOf("id" to "minecraft:stone")))
        valid(tick("type" to "minecraft:set_block_properties", "properties" to mapOf("lit" to "true")))
        val particles = arrayOf("type" to "minecraft:spawn_particles", "particle" to mapOf("type" to "minecraft:soul"), "horizontal_position" to mapOf("type" to "in_bounding_box"), "vertical_position" to mapOf("type" to "entity_position"), "horizontal_velocity" to emptyMap<String, Any>())
        valid(tick(*particles, "vertical_velocity" to emptyMap<String, Any>()))
        invalid(tick(*particles))
        invalid(mapOf("minecraft:damage" to listOf(mapOf("effect" to simpleValue, "requirements" to mapOf("type" to "minecraft:damage_source_properties", "predicate" to mapOf("tags" to listOf(mapOf("expected" to true))))))))
    }

    fun `loot conditions and number providers of enchantments follow their registries`() {
        val references = SyncedReferences()
        fun decode(requirements: Any) = SyncedSchemas.decode(enchantment, sharpness + ("effects" to mapOf("minecraft:damage" to listOf(mapOf("effect" to mapOf("type" to "minecraft:add", "value" to 1.0f), "requirements" to requirements)))), references)
        fun chance(chance: Any) = mapOf("type" to "minecraft:random_chance", "chance" to chance)
        val killed = mapOf("type" to "minecraft:killed_by_player")
        for (valid in listOf(
            mapOf("type" to "any_of", "terms" to killed), "lb:predicate", mapOf("type" to "survives_explosion"), mapOf("type" to "inverted", "term" to "lb:predicate"),
            mapOf("type" to "entity_properties", "entity" to "this"), mapOf("type" to "match_tool"), mapOf("type" to "location_check"), mapOf("type" to "damage_source_properties"),
            mapOf("type" to "match_tool", "predicate" to mapOf("count" to 3)),
            mapOf("type" to "damage_source_properties", "predicate" to mapOf("tags" to listOf(mapOf("id" to listOf("minecraft:arrow"), "expected" to true)))),
            mapOf("type" to "entity_scores", "entity" to "this", "scores" to mapOf("a" to mapOf("min" to 1), "b" to 2)),
            mapOf("type" to "match_block", "blocks" to "minecraft:stone"),
            mapOf("type" to "time_check", "clock" to "minecraft:overworld", "period" to 24000L, "value" to mapOf("min" to 0, "max" to mapOf("type" to "from_float", "input" to 2.5f))),
            mapOf("type" to "random_chance_with_enchanted_bonus", "unenchanted_chance" to 0.5f, "enchanted_chance" to 1.0f, "enchantment" to "minecraft:sharpness"),
            mapOf("type" to "table_bonus", "enchantment" to "minecraft:sharpness", "chances" to listOf(0.1f)),
            mapOf("type" to "int_value_check", "value" to mapOf("type" to "score", "target" to "this", "score" to "a"), "test" to 1),
            mapOf("type" to "float_value_check", "value" to mapOf("type" to "sqrt", "input" to 2.0f), "test" to mapOf("max" to 2.0f)),
            mapOf("type" to "environment_attribute_check", "attribute" to "minecraft:a", "value" to 1),
            chance(mapOf("type" to "uniform", "min" to 0.0f, "max" to mapOf("type" to "conditional", "condition" to killed, "on_true" to 1.0f))),
            chance(mapOf("type" to "weighted_list", "distribution" to listOf(mapOf("data" to 1.0f, "weight" to 0), mapOf("data" to 2.0f, "weight" to 1)))),
            mapOf("type" to "nope", "anything" to 1), mapOf("type" to "inverted", "term" to mapOf("type" to "nope")), chance(mapOf("type" to "nope")),
        )) decode(valid)
        for (invalid in listOf(
            mapOf("type" to "any_of"), mapOf("type" to "inverted"), mapOf("type" to "table_bonus", "enchantment" to "minecraft:sharpness", "chances" to emptyList<Float>()),
            chance(mapOf("type" to "score", "target" to "this", "score" to "a")), chance(mapOf("type" to "uniform", "min" to 0.0f)), chance(mapOf("type" to "Not An Id")),
            chance(mapOf("type" to "weighted_list", "distribution" to listOf(mapOf("data" to 1.0f, "weight" to 0)))),
            mapOf("type" to "int_value_check", "value" to mapOf("type" to "sqrt", "input" to 1), "test" to 1),
        )) assertEquals(((decode(invalid) as Map<*, *>)["effects"] as Map<*, *>)["minecraft:damage"], emptyList<Any>())
    }

    fun `block predicate tag names are not resolved on decode`() {
        val references = SyncedReferences()
        val disk = mapOf("minecraft:location_changed" to listOf(mapOf("effect" to mapOf(
            "type" to "minecraft:replace_disk", "block_state" to mapOf("id" to "minecraft:stone"), "radius" to 1.0f, "height" to 1.0f, "offset" to listOf(0, -1, 0),
            "predicate" to mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:air"),
        ))))
        SyncedSchemas.decode(enchantment, sharpness + ("effects" to disk), references)
        references.check(registries(), TagManager())
    }

    fun `block predicates validate fields and bounds`() {
        fun valid(predicate: Any) = BlockPredicates.validate(predicate)
        valid(mapOf("type" to "matching_blocks", "blocks" to listOf("minecraft:stone", "minecraft:dirt")))
        valid(mapOf("type" to "matching_block_tag", "tag" to "minecraft:air"))
        valid(mapOf("type" to "would_survive", "state" to mapOf("id" to "minecraft:stone")))
        valid(mapOf("type" to "unobstructed", "offset" to listOf(100, -100, 0)))
        valid(mapOf("type" to "all_of", "predicates" to emptyList<Any>()))
        valid(mapOf("type" to "matching_fluids", "fluids" to "minecraft:water", "state" to mapOf("source" to "true", "level" to mapOf("min" to "1"))))
        valid(mapOf("type" to "matching_biomes", "biomes" to "#minecraft:plains"))
        assertThrows { valid(mapOf("type" to "matching_block_tag", "tag" to "#minecraft:air")) }
        assertThrows { valid(mapOf("type" to "matching_block_tag", "tag" to "")) }
        assertThrows { valid(mapOf("type" to "matching_block_tag", "tag" to "Bad Tag")) }
        assertThrows { valid(mapOf("type" to "matching_blocks", "blocks" to listOf(1))) }
        assertThrows { valid(mapOf("type" to "matching_blocks", "blocks" to "Bad Tag")) }
        assertThrows { valid(mapOf("type" to "matching_fluids", "fluids" to "minecraft:water", "state" to mapOf("source" to 1))) }
        assertThrows { valid(mapOf("type" to "matching_fluids", "fluids" to "minecraft:water", "state" to mapOf("source" to mapOf("other" to "x")))) }
        assertThrows { valid(mapOf("type" to "has_sturdy_face", "direction" to "sideways")) }
        valid(mapOf("type" to "would_survive", "state" to "minecraft:stone"))
        valid(mapOf("type" to "would_survive", "state" to mapOf("id" to "minecraft:stone", "properties" to mapOf("a" to 1))))
        assertThrows { valid(mapOf("type" to "would_survive")) }
        assertThrows { valid(mapOf("type" to "would_survive", "state" to mapOf("Name" to "minecraft:stone"))) }
        assertThrows { valid(mapOf("type" to "solid", "offset" to listOf(17, 0, 0))) }
        valid(mapOf("type" to "solid", "offset" to listOf(Int.MIN_VALUE, 0, 0)))
        assertThrows { valid(mapOf("type" to "height_range", "min_inclusive" to mapOf("absolute" to 1), "max_inclusive" to mapOf("unknown" to 2))) }
        assertThrows { valid(mapOf("type" to "height_range", "min_inclusive" to mapOf("absolute" to 1), "max_inclusive" to mapOf("absolute" to 3000))) }
        assertThrows { valid(mapOf("type" to "below_heightmap", "heightmap" to "NOPE")) }
        assertThrows { valid(mapOf("type" to "matching_biomes", "biomes" to 3)) }
        assertThrows { valid(mapOf("type" to "volume_match", "min" to listOf(0, 0, 0), "max" to listOf(-1, 0, 0), "match" to mapOf("type" to "true"))) }
        assertThrows { valid(mapOf("type" to 5)) }
        assertThrows { valid(mapOf("type" to "all_of")) }
    }

    fun `dialog registry references check nested components and dialog tags`() {
        val dialog = mapOf(
            "type" to "minecraft:notice", "title" to "t",
            "body" to mapOf("type" to "minecraft:item", "item" to mapOf(
                "id" to "minecraft:stone",
                "components" to mapOf("minecraft:enchantments" to mapOf("minecraft:missing" to 1)),
            )),
        )
        kept("dialog", dialog)
        val listed = mapOf("type" to "minecraft:dialog_list", "title" to "t", "dialogs" to "#minecraft:quick_actions")
        kept("dialog", listed)
        val registries = registries()
        collector().apply {
            addEntries(rl("dialog"), listOf(rl("x") to listed))
            addTags(mapOf(rl("dialog") to mapOf(rl("quick_actions") to ids())))
        }.finish(registries)
        val nested = mapOf(
            "type" to "minecraft:notice", "title" to "t",
            "body" to mapOf("type" to "minecraft:item", "item" to mapOf(
                "id" to "minecraft:stone", "components" to mapOf(
                    "minecraft:enchantments" to mapOf("minecraft:sharpness" to 1),
                    "minecraft:can_break" to mapOf("blocks" to "#minecraft:logs"),
                ),
            )),
        )
        collector().apply {
            addEntries(rl("dialog"), listOf(rl("x") to nested))
            addEntries(enchantment, listOf(rl("sharpness") to sharpness))
            addTags(mapOf(
                rl("dialog") to mapOf(rl("quick_actions") to ids()),
                rl("enchantment") to mapOf(rl("sharpness") to ids(0)),
                rl("block") to mapOf(rl("logs") to ids()),
            ))
        }.finish(registries, TagManager(), KnownPackRepository.EMPTY, setOf(item, rl("block")))
    }

    /** Dialogs are built before the block transformers they can name, so a reference is checked once the replacement transformers are bound. */
    fun `a reconfiguration keeps dialogs with unbound item references`() {
        val registries = registries()
        val transformer = valid(rl("block_transformer"))
        collector().apply { addEntries(rl("block_transformer"), listOf(rl("old") to transformer)) }.finish(registries)
        fun dialog(transforms: String) = mapOf(
            "type" to "minecraft:notice", "title" to "t",
            "body" to mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "components" to mapOf("minecraft:block_transformer" to transforms))),
        )
        fun reconfigure(dialog: Map<String, Any>) = collector().apply {
            addEntries(rl("dialog"), listOf(rl("x") to dialog))
            addEntries(rl("block_transformer"), listOf(rl("new") to transformer))
        }.finish(registries)

        for (transforms in listOf("minecraft:new", "minecraft:old", "minecraft:missing")) {
            reconfigure(dialog(transforms))
            assertEquals(registries.syncedData[rl("dialog")], mapOf(rl("x") to dialog(transforms)))
        }
    }

    fun `synchronized tag ids are filtered`() {
        val registries = registries()
        val tags = collector().apply {
            addEntries(trimPattern, listOf(rl("a") to pattern, rl("b") to pattern))
            addTags(mapOf(trimPattern to mapOf(rl("t") to ids(-1, 0, 1, 5, 0))))
        }.finish(registries)
        assertEquals(tags.ids[trimPattern]!![rl("t")]!!.toList(), listOf(0, 1, 0))
    }

    private fun finishWith(registry: String, data: Any, registries: Registries = registries()) = collector().apply {
        addEntries(rl("damage_type"), listOf(rl("a") to valid(rl("damage_type"))))
        addEntries(rl(registry), listOf(rl("x") to data))
    }.finish(registries)

    private fun enchanted(effects: Map<String, Any>, registries: Registries = registries()) = finishWith("enchantment", sharpness + ("effects" to effects), registries)

    private fun stack(item: String, vararg enchantments: Pair<String, Int>) = ItemStack(object : Item(rl(item)) {}, components = ItemComponents(added = mapOf(rl("enchantments") to enchantments.associate { (name, level) -> rl(name) to level })))

    private val linear = mapOf("type" to "minecraft:linear", "base" to 0.1f, "per_level_above_first" to 0.05f)
    private val speed = mapOf("id" to "lb:zap", "attribute" to "minecraft:movement_speed", "amount" to linear, "operation" to "add_multiplied_total")

    fun `sound variant sounds are optional built-in sound event holders`() {
        val none = emptyMap<String, Any>()
        val sounds = mapOf("ambient_sound" to "minecraft:entity.wolf.ambient", "step_sound" to mapOf("sound_id" to "lb:step", "range" to 8.0f), "lb:unknown" to 1)
        finishWith("wolf_sound_variant", mapOf("adult_sounds" to sounds, "baby_sounds" to none))
        finishWith("cow_sound_variant", mapOf("hurt_sound" to "minecraft:entity.cow.hurt"))
        kept("wolf_sound_variant", mapOf("adult_sounds" to mapOf("growl_sound" to "minecraft:entity.wolf.missing"), "baby_sounds" to none))
        repaired("cat_sound_variant", mapOf("adult_sounds" to none, "baby_sounds" to mapOf("purr_sound" to 3)), "baby_sounds" to none)
        repaired("pig_sound_variant", mapOf("adult_sounds" to mapOf("eat_sound" to mapOf("range" to 1.0f)), "baby_sounds" to none), "adult_sounds" to none)
        kept("chicken_sound_variant", mapOf("adult_sounds" to none, "baby_sounds" to mapOf("step_sound" to "minecraft:entity.chicken.missing")))
        kept("cow_sound_variant", mapOf("death_sound" to "minecraft:entity.cow.missing"))
    }

    @Suppress("UNCHECKED_CAST")
    fun `sulfur cube archetype fields`() {
        val modifier = mapOf("attribute" to "minecraft:bounciness", "id" to "minecraft:a", "amount" to 0.5, "operation" to "add_value")
        val sounds = mapOf("hit_sound" to "minecraft:entity.sulfur_cube.bounce", "push_sound" to mapOf("sound_id" to "lb:push"), "push_sound_impulse_threshold" to 0.1f, "push_sound_cooldown" to 5.0f)
        val sulfur = mapOf(
            "items" to emptyList<String>(), "attribute_modifiers" to listOf(modifier),
            "knockback_modifiers" to mapOf("horizontal_power" to 1.0f, "vertical_power" to 1.0f), "sound_settings" to sounds,
        )
        fun damage(amount: Any) = "contact_damage" to mapOf("damage_type" to "minecraft:a", "amount" to amount, "attribute_to_source" to false)
        finishWith("sulfur_cube_archetype", sulfur)
        finishWith("sulfur_cube_archetype", sulfur + mapOf(
            "buoyant" to 1.toByte(), "lb:unknown" to 1, "explosion" to mapOf("power" to 3, "causes_fire" to false, "fuse" to 120),
            damage(mapOf("type" to "minecraft:uniform", "min_inclusive" to 0.0f, "max_exclusive" to 2.0f)),
        ))
        finishWith("sulfur_cube_archetype", sulfur + damage(1.0f))
        val left = mapOf("attribute_modifiers" to emptyList<Any>(), "buoyant" to false, "sound_settings" to sounds - "push_sound")
        fun invalid(change: Pair<String, Any>) = repaired("sulfur_cube_archetype", sulfur + change, change.first to left[change.first], "knockback_modifiers" to sulfur["knockback_modifiers"])
        kept("sulfur_cube_archetype", sulfur + ("attribute_modifiers" to listOf(modifier + ("attribute" to "minecraft:missing"))), "attribute_modifiers")
        invalid("attribute_modifiers" to listOf(modifier + ("operation" to "add")))
        invalid("attribute_modifiers" to listOf(modifier - "amount"))
        invalid("buoyant" to "yes")
        invalid("explosion" to mapOf("power" to -1, "causes_fire" to false, "fuse" to 1))
        invalid("explosion" to mapOf("power" to 0, "causes_fire" to false, "fuse" to 0))
        invalid(damage(-1.0f))
        invalid(damage(mapOf("type" to "minecraft:uniform", "min_inclusive" to 1.0f, "max_exclusive" to 1.0f)))
        invalid(damage(mapOf("type" to "minecraft:uniform", "min_inclusive" to -1.0f, "max_exclusive" to 1.0f)))
        invalid(damage(Float.POSITIVE_INFINITY))
        invalid(damage(Float.NaN))
        invalid(damage(mapOf("type" to "minecraft:uniform", "min_inclusive" to 0.0f, "max_exclusive" to Float.POSITIVE_INFINITY)))
        invalid(damage(mapOf("type" to "minecraft:clamped_normal", "mean" to 1.0f, "deviation" to 1.0f, "min" to 0.0f, "max" to Float.NaN)))
        invalid(damage(mapOf("type" to "minecraft:trapezoid", "min" to 0.0f, "max" to Float.POSITIVE_INFINITY, "plateau" to 1.0f)))
        kept("sulfur_cube_archetype", sulfur + ("sound_settings" to sounds + ("hit_sound" to "minecraft:entity.sulfur_cube.missing")), "sound_settings")
        invalid("sound_settings" to sounds + ("push_sound" to 5))
    }

    fun `enchantment value effects and attributes decode`() {
        enchanted(mapOf(
            "minecraft:attributes" to listOf(speed, speed + ("amount" to 2.0f)),
            "crossbow_charge_time" to mapOf("type" to "minecraft:all_of", "effects" to listOf(
                mapOf("type" to "add", "value" to linear),
                mapOf("type" to "minecraft:remove_binomial", "chance" to mapOf("type" to "minecraft:lookup", "values" to listOf(0.5f), "fallback" to mapOf("type" to "minecraft:clamped", "value" to linear, "min" to 0.0f, "max" to 1.0f))),
            )),
            "minecraft:trident_spin_attack_strength" to mapOf(
                "type" to "minecraft:exponential", "base" to mapOf("type" to "minecraft:fraction", "numerator" to 1.0f, "denominator" to mapOf("type" to "minecraft:levels_squared", "added" to 1.0f)),
                "exponent" to mapOf("type" to "minecraft:exponent", "base" to 2.0f, "power" to linear),
            ),
        ))
        fun invalid(effects: Map<String, Any>) = repaired("enchantment", sharpness + ("effects" to effects), "effects" to effects.filterValues { it is List<*> }.mapValues { emptyList<Any>() })
        invalid(mapOf("minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:all_of", "effects" to "x")))
        invalid(mapOf("minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:add")))
        val registries = registries()
        enchanted(mapOf("minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:divide", "value" to 1.0f)), registries)
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow", "x" to 1), Random(0), registries), 25)
        invalid(mapOf("minecraft:trident_spin_attack_strength" to mapOf("type" to "minecraft:set", "value" to mapOf("type" to "minecraft:constant", "value" to 1.0f))))
        invalid(mapOf("trident_spin_attack_strength" to mapOf("type" to "minecraft:set", "value" to mapOf("type" to "minecraft:clamped", "value" to 1.0f, "min" to 1.0f, "max" to 1.0f))))
        invalid(mapOf("minecraft:trident_spin_attack_strength" to mapOf("type" to "minecraft:set", "value" to mapOf("type" to "minecraft:lookup", "values" to "x", "fallback" to 1.0f))))
        kept("enchantment", sharpness + ("effects" to mapOf("minecraft:attributes" to listOf(speed + ("attribute" to "minecraft:missing")))), "effects")
        invalid(mapOf("attributes" to listOf(speed + ("operation" to "add"))))
        invalid(mapOf("minecraft:attributes" to listOf(speed - "amount")))
    }

    fun `bare effect component keys apply at runtime`() {
        val registries = registries()
        enchanted(mapOf("crossbow_charge_time" to mapOf("type" to "add", "value" to -0.25f), "attributes" to listOf(speed)), registries)
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow", "x" to 1), Random(0), registries), 20)
        assertEquals(tooltip("book", registries, TagManager(), "enchantments" to linkedMapOf(rl("x") to 3)).last().message, "attribute.modifier.plus.2(20, attribute.name.movement_speed)")
    }

    fun `level zero shows an untagged name and keeps attribute modifiers`() {
        val registries = registries()
        enchanted(mapOf("minecraft:attributes" to listOf(speed)), registries)
        val lines = tooltip("book", registries, TagManager(), "enchantments" to linkedMapOf(rl("x") to 0))
        assertEquals(lines.first().message, "Sharpness enchantment.level.0")
        assertEquals(lines.last().message, "attribute.modifier.plus.2(5, attribute.name.movement_speed)")
    }

    fun `late lookup failures go to the error route`() {
        val registries = registries()
        val errors = ArrayList<Throwable>()
        registries.onSyncedDataError = { errors += it }
        val lookup = mapOf("type" to "minecraft:lookup", "values" to listOf(1.0f), "fallback" to 2.0f)
        enchanted(mapOf(
            "minecraft:attributes" to listOf(speed + ("amount" to lookup)),
            "minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:add", "value" to lookup),
            "minecraft:trident_spin_attack_strength" to mapOf("type" to "minecraft:set", "value" to lookup),
        ), registries)
        val lines = tooltip("book", registries, TagManager(), "enchantments" to linkedMapOf(rl("x") to 0))
        assertTrue(lines.none { it.message.startsWith("attribute.modifier") })
        assertEquals(errors.size, 1)
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow", "x" to 0), Random(0), registries), 25)
        assertEquals(PerItemPredictions.riptideSpinStrength(stack("trident", "x" to 0), registries), 0.0f)
        assertEquals(errors.size, 3)
        assertEquals(PerItemPredictions.riptideSpinStrength(stack("trident", "x" to 1), registries), 1.0f)
        assertEquals(registries.evaluateSynced<Int> { throw StackOverflowError() }, null)
        assertTrue(errors.last() is StackOverflowError)
    }

    fun `late synchronized data failures disconnect the session`() {
        val template = createSession()
        val session = PlaySession(NetworkConnection(ServerAddress("h"), false), template.account, template.version, template.profiles)
        val lookup = mapOf("type" to "minecraft:lookup", "values" to listOf(1.0f), "fallback" to 2.0f)
        enchanted(mapOf("minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:add", "value" to lookup)), session.registries)
        PerItemPredictions.crossbowChargeDuration(stack("crossbow", "x" to 0), Random(0), session.registries)
        assertTrue(session.error is PacketHandleException)
    }

    fun `block states inside enchantment effects`() {
        val effects = "minecraft:location_changed"
        fun entry(effect: Map<String, Any>) = sharpness + ("effects" to mapOf(effects to listOf(mapOf("effect" to effect))))
        fun valid(effect: Map<String, Any>) = assertEquals(((SyncedSchemas.decode(enchantment, entry(effect)) as Map<*, *>)["effects"] as Map<*, *>)[effects], listOf(mapOf("effect" to effect)))
        fun invalid(effect: Map<String, Any>) = repaired("enchantment", entry(effect), "effects" to mapOf(effects to emptyList<Any>()))

        val replace = mapOf("type" to "minecraft:replace_block", "block_state" to mapOf("id" to "minecraft:stone"))
        fun survives(state: Any) = mapOf("type" to "minecraft:would_survive", "state" to state)
        valid(replace)
        invalid(replace - "block_state")
        for (effect in listOf(replace, replace + mapOf("type" to "minecraft:replace_disk", "radius" to 1.0f, "height" to 1.0f))) {
            valid(effect + ("predicate" to survives("minecraft:oak_log")))
            valid(effect + ("predicate" to survives(mapOf("id" to "minecraft:oak_log", "Properties" to mapOf("axis" to "x")))))
            invalid(effect + ("predicate" to survives(mapOf("Name" to "minecraft:oak_log"))))
            invalid(effect + ("predicate" to mapOf("type" to "minecraft:not", "predicate" to survives(mapOf("Name" to "minecraft:oak_log")))))
        }

        val position = mapOf("type" to "in_bounding_box")
        fun spawn(particle: Any) = mapOf(
            "type" to "minecraft:spawn_particles", "particle" to particle, "horizontal_position" to position, "vertical_position" to position,
            "horizontal_velocity" to emptyMap<String, Any>(), "vertical_velocity" to emptyMap<String, Any>(),
        )
        val explode = mapOf("type" to "minecraft:explode", "block_interaction" to "none", "radius" to 1.0f)
        for (type in listOf("block", "block_marker", "falling_dust", "dust_pillar", "block_crumble")) {
            val particle = mapOf("type" to "minecraft:$type")
            for (state in listOf("minecraft:oak_log", mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "x")))) {
                valid(spawn(particle + ("block_state" to state)))
                valid(explode + ("small_particle" to particle + ("block_state" to state)))
            }
            for (bad in listOf(particle, particle + ("block_state" to mapOf("Name" to "minecraft:oak_log")))) {
                invalid(spawn(bad))
                invalid(explode + ("small_particle" to bad))
                invalid(explode + ("large_particle" to bad))
                invalid(explode + ("block_particles" to listOf(mapOf("particle" to bad))))
            }
        }
        valid(spawn(mapOf("type" to "minecraft:smoke")))
    }

    fun `block states inside particle attributes`() {
        fun ambient(state: Any?) = AmbientAttributeParser.ambientParticles(listOf(mapOf("particle" to mapOf("type" to "minecraft:block", "block_state" to state), "probability" to 0.5f)))
        assertEquals(ambient("minecraft:oak_log")!!.single().options, mapOf("block_state" to "minecraft:oak_log"))
        assertNotNull(ambient(mapOf("id" to "minecraft:oak_log")))
        assertNull(ambient(null))
        assertNull(ambient(mapOf("Name" to "minecraft:oak_log")))
        assertNull(AmbientAttributeParser.particleId("minecraft:block"))
        assertEquals(AmbientAttributeParser.particleId(mapOf("type" to "minecraft:falling_dust", "block_state" to "minecraft:sand")), rl("falling_dust"))
        assertEquals(AmbientAttributeParser.particleId("minecraft:smoke"), rl("smoke"))

        val session = createSession()
        val type = session.registries.particleType[rl("block")]!!
        fun state(data: Any) = (ParticleDataFactories.fromOptions(session, type, mapOf("block_state" to data)) as BlockParticleData).blockState?.let(BlockStateDataCodec::properties)
        assertEquals(state("minecraft:oak_log"), mapOf("axis" to "y"))
        assertEquals(state(mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "x"))), mapOf("axis" to "x"))
        assertEquals(state(mapOf("id" to "minecraft:oak_log", "Properties" to mapOf("axis" to "x"))), mapOf("axis" to "y"))
        assertEquals(state(mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "q", "foo" to "1"))), mapOf("axis" to "y"))
    }

    fun `replace disk predicates follow the block predicate rules`() {
        fun disk(predicate: Any) = mapOf("minecraft:location_changed" to listOf(mapOf("effect" to mapOf(
            "type" to "minecraft:replace_disk", "block_state" to mapOf("id" to "minecraft:a"), "radius" to 1.0f, "height" to 1.0f, "offset" to listOf(0, -1, 0), "predicate" to predicate,
        ))))
        val references = SyncedReferences()
        fun validate(predicate: Any) = SyncedSchemas.decode(enchantment, sharpness + ("effects" to disk(predicate)), references)
        fun invalid(predicate: Any) = repaired("enchantment", sharpness + ("effects" to disk(predicate)), "effects" to mapOf("minecraft:location_changed" to emptyList<Any>()))
        validate(mapOf("type" to "minecraft:all_of", "predicates" to listOf(
            mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:air"),
            mapOf("type" to "minecraft:solid", "offset" to listOf(16, -16, 0)),
            mapOf("type" to "minecraft:not", "predicate" to mapOf("type" to "minecraft:replaceable")),
            mapOf("type" to "minecraft:any_of", "predicates" to emptyList<Any>()),
            mapOf("type" to "minecraft:unobstructed", "offset" to listOf(100, 0, 0)),
            mapOf("type" to "minecraft:true"),
        )))
        invalid(mapOf("type" to "minecraft:solid", "offset" to listOf(17, 0, 0)))
        invalid(mapOf("type" to "minecraft:shiny"))
        invalid(mapOf("type" to "minecraft:volume_match", "min" to listOf(1, 0, 0), "max" to listOf(0, 0, 0), "match" to mapOf("type" to "minecraft:true")))
        val sulfur = mapOf(
            "items" to emptyList<String>(), "attribute_modifiers" to emptyList<Any>(), "knockback_modifiers" to mapOf("horizontal_power" to 1.0f, "vertical_power" to 1.0f),
            "sound_settings" to mapOf("push_sound_impulse_threshold" to 0.1f, "push_sound_cooldown" to 5.0f),
            "location_based_effects" to (disk(mapOf("type" to "minecraft:solid", "offset" to listOf(0, 17, 0)))["minecraft:location_changed"] as List<*>),
        )
        repaired("sulfur_cube_archetype", sulfur, "location_based_effects" to emptyList<Any>())
    }
}
