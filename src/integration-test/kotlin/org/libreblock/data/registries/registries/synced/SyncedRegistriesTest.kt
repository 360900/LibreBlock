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

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.GrassColorModifiers
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.enchantment.EnchantmentValues
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.instrument.InstrumentUse
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.tint.BiomeInfoNoise
import org.libreblock.gui.rendering.tint.sampler.SampledColor
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.DryFoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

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
        "jukebox_song" -> mapOf("sound_event" to "minecraft:a", "description" to "a", "length_in_seconds" to 1.0f, "comparator_output" to 0)
        "instrument" -> mapOf("sound_event" to "minecraft:a", "description" to "a", "use_duration" to 1.0f, "range" to 1.0f)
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
        assertThrows { collector().apply { packs = selected.subList(0, 1); addEntries(trimPattern, listOf(rl("broken") to null)) }.finish(registries(), repository = repository) }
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

    fun `duplicate registry entries fail`() {
        assertThrows { collector().apply { addEntries(trimPattern, listOf(rl("a") to pattern)); addEntries(trimPattern, listOf(rl("a") to pattern)) }.finish(registries()) }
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

    fun `timeline clocks must be bound`() {
        val registries = registries()
        assertThrows { collector().apply { addEntries(rl("timeline"), listOf(rl("day") to timeline(24000))) }.finish(registries) }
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
        assertEquals(EnchantmentValues.crossbowChargeTicks(listOf(linear to 3)), 10)
        assertEquals(EnchantmentValues.crossbowChargeTicks(listOf(mapOf("type" to "minecraft:add", "value" to -2.0f) to 1)), 0)
        assertEquals(EnchantmentValues.crossbowChargeTicks(emptyList()), 25)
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
        SyncedSchemas.validate(rl("wolf_variant"), valid(rl("wolf_variant")), references)
        assertThrows { SyncedSchemas.validate(rl("wolf_variant"), validMap("wolf_variant") - "baby_assets", references) }
        assertThrows { SyncedSchemas.validate(rl("cow_variant"), validMap("cow_variant") + ("model" to "hot"), references) }
        assertThrows { SyncedSchemas.validate(rl("cat_variant"), validMap("cat_variant") - "baby_asset_id", references) }
        SyncedSchemas.validate(rl("cow_sound_variant"), emptyMap<String, Any>(), references)
        assertThrows { SyncedSchemas.validate(rl("pig_sound_variant"), validMap("pig_sound_variant") - "baby_sounds", references) }
        SyncedSchemas.validate(rl("damage_type"), validMap("damage_type") + ("effects" to "freezing"), references)
        assertThrows { SyncedSchemas.validate(rl("damage_type"), validMap("damage_type") + ("scaling" to "sometimes"), references) }
        assertThrows { SyncedSchemas.validate(rl("damage_type"), validMap("damage_type") + ("effects" to "tickling"), references) }
        assertThrows { SyncedSchemas.validate(rl("trim_material"), validMap("trim_material") - "palette_id", references) }
        assertThrows { SyncedSchemas.validate(rl("block_transformer"), listOf(mapOf("block_state_provider" to mapOf("id" to "minecraft:dirt"), "particle" to "sparkle")), references) }
        assertThrows { SyncedSchemas.validate(rl("enchantment"), sharpness + ("slots" to listOf("tail")), references) }
    }

    fun `test instances and environments`() {
        val references = SyncedReferences()
        val instance = mapOf("type" to "minecraft:block_based", "environment" to mapOf("type" to "minecraft:weather", "weather" to "rain"), "structure" to "minecraft:a", "max_ticks" to 1)
        SyncedSchemas.validate(rl("test_instance"), instance + ("padding" to 128), references)
        assertThrows { SyncedSchemas.validate(rl("test_instance"), instance + ("padding" to 129), references) }
        assertThrows { SyncedSchemas.validate(rl("test_instance"), instance + ("max_ticks" to 0), references) }
        assertThrows { SyncedSchemas.validate(rl("test_environment"), mapOf("type" to "minecraft:weather", "weather" to "snow"), references) }
        assertThrows { SyncedSchemas.validate(rl("test_environment"), mapOf("type" to "minecraft:unknown"), references) }
    }

    fun `unbound references fail when frozen`() {
        assertThrows { collector().apply { addEntries(enchantment, listOf(rl("sharpness") to sharpness + ("exclusive_set" to "minecraft:smite"))) }.finish(registries()) }
        collector().apply { addEntries(enchantment, listOf(rl("sharpness") to sharpness + ("exclusive_set" to "minecraft:sharpness"))) }.finish(registries())
        assertThrows { collector().apply { addEntries(enchantment, listOf(rl("sharpness") to sharpness + ("exclusive_set" to "#minecraft:exclusive_set/damage"))) }.finish(registries()) }
        collector().apply {
            addEntries(enchantment, listOf(rl("sharpness") to sharpness + ("exclusive_set" to "#minecraft:exclusive_set/damage")))
            addTags(mapOf(enchantment to mapOf(rl("exclusive_set/damage") to ids(0))))
        }.finish(registries())
        assertThrows { collector().apply { addEntries(rl("test_environment"), listOf(rl("noon") to mapOf("type" to "minecraft:clock_time", "clock" to "minecraft:overworld", "time" to 0))) }.finish(registries()) }
        assertThrows { collector().apply { addEntries(rl("block_transformer"), listOf(rl("axe") to listOf(mapOf("block_state_provider" to "minecraft:strip")))) }.finish(registries()) }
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
            addEntries(rl("instrument"), listOf(rl("ponder_goat_horn") to mapOf("sound_event" to "minecraft:a", "description" to "Ponder", "use_duration" to 1.0f, "range" to 1.0f)))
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
        collector().apply { addEntries(rl("instrument"), listOf(rl("ponder_goat_horn") to mapOf("sound_event" to "minecraft:horn", "description" to "a", "use_duration" to 7.0f, "range" to 256.0f))) }.finish(registries)
        val stack = ItemStack(object : Item(rl("goat_horn")) {}, components = ItemComponents(added = mapOf(rl("instrument") to Codecs.IdOr<Any?>(0, null))))
        assertEquals(PerItemPredictions.instrumentInfo(stack, registries), PerItemPredictions.InstrumentInfo(rl("horn"), 7.0f, 256.0f))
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
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow", "quick_charge" to 3), registries), 10)
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow"), registries), 25)
        assertEquals(PerItemPredictions.riptideSpinStrength(stack("trident", "riptide" to 3), registries), 3.0f)
        assertEquals(PerItemPredictions.riptideSpinStrength(stack("trident"), registries), 0.0f)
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
        assertThrows { finishWith("wolf_sound_variant", mapOf("adult_sounds" to mapOf("growl_sound" to "minecraft:entity.wolf.missing"), "baby_sounds" to none)) }
        assertThrows { finishWith("cat_sound_variant", mapOf("adult_sounds" to none, "baby_sounds" to mapOf("purr_sound" to 3))) }
        assertThrows { finishWith("pig_sound_variant", mapOf("adult_sounds" to mapOf("eat_sound" to mapOf("range" to 1.0f)), "baby_sounds" to none)) }
        assertThrows { finishWith("chicken_sound_variant", mapOf("adult_sounds" to none, "baby_sounds" to mapOf("step_sound" to "minecraft:entity.chicken.missing"))) }
        assertThrows { finishWith("cow_sound_variant", mapOf("death_sound" to "minecraft:entity.cow.missing")) }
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
        fun invalid(vararg changes: Pair<String, Any>) = assertThrows { finishWith("sulfur_cube_archetype", sulfur + changes) }
        invalid("attribute_modifiers" to listOf(modifier + ("attribute" to "minecraft:missing")))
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
        invalid("sound_settings" to sounds + ("hit_sound" to "minecraft:entity.sulfur_cube.missing"))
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
        fun invalid(effects: Map<String, Any>) = assertThrows { enchanted(effects) }
        invalid(mapOf("minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:all_of", "effects" to "x")))
        invalid(mapOf("minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:add")))
        invalid(mapOf("minecraft:crossbow_charge_time" to mapOf("type" to "minecraft:divide", "value" to 1.0f)))
        invalid(mapOf("minecraft:trident_spin_attack_strength" to mapOf("type" to "minecraft:set", "value" to mapOf("type" to "minecraft:constant", "value" to 1.0f))))
        invalid(mapOf("trident_spin_attack_strength" to mapOf("type" to "minecraft:set", "value" to mapOf("type" to "minecraft:clamped", "value" to 1.0f, "min" to 1.0f, "max" to 1.0f))))
        invalid(mapOf("minecraft:trident_spin_attack_strength" to mapOf("type" to "minecraft:set", "value" to mapOf("type" to "minecraft:lookup", "values" to "x", "fallback" to 1.0f))))
        invalid(mapOf("minecraft:attributes" to listOf(speed + ("attribute" to "minecraft:missing"))))
        invalid(mapOf("attributes" to listOf(speed + ("operation" to "add"))))
        invalid(mapOf("minecraft:attributes" to listOf(speed - "amount")))
    }

    fun `bare effect component keys apply at runtime`() {
        val registries = registries()
        enchanted(mapOf("crossbow_charge_time" to mapOf("type" to "add", "value" to -0.25f), "attributes" to listOf(speed)), registries)
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow", "x" to 1), registries), 20)
        assertEquals(tooltip("book", registries, TagManager(), "enchantments" to linkedMapOf(rl("x") to 3)).last().message, "attribute.modifier.plus.2(20, attribute.name.movement_speed)")
    }

    fun `level zero hides the name but keeps attribute modifiers`() {
        val registries = registries()
        enchanted(mapOf("minecraft:attributes" to listOf(speed)), registries)
        val lines = tooltip("book", registries, TagManager(), "enchantments" to linkedMapOf(rl("x") to 0))
        assertTrue(lines.none { it.message.startsWith("Sharpness") })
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
        assertEquals(PerItemPredictions.crossbowChargeDuration(stack("crossbow", "x" to 0), registries), 25)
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
        PerItemPredictions.crossbowChargeDuration(stack("crossbow", "x" to 0), session.registries)
        assertTrue(session.error is PacketHandleException)
    }

    fun `replace disk predicates follow the block predicate rules`() {
        fun disk(predicate: Any) = mapOf("minecraft:location_changed" to listOf(mapOf("effect" to mapOf(
            "type" to "minecraft:replace_disk", "block_state" to mapOf("id" to "minecraft:a"), "radius" to 1.0f, "height" to 1.0f, "predicate" to predicate,
        ))))
        val references = SyncedReferences()
        fun validate(predicate: Any) = SyncedSchemas.validate(enchantment, sharpness + ("effects" to disk(predicate)), references)
        validate(mapOf("type" to "minecraft:all_of", "predicates" to listOf(
            mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:air"),
            mapOf("type" to "minecraft:solid", "offset" to listOf(16, -16, 0)),
            mapOf("type" to "minecraft:not", "predicate" to mapOf("type" to "minecraft:replaceable")),
            mapOf("type" to "minecraft:any_of", "predicates" to emptyList<Any>()),
            mapOf("type" to "minecraft:unobstructed", "offset" to listOf(100, 0, 0)),
            mapOf("type" to "minecraft:true"),
        )))
        assertThrows { validate(mapOf("type" to "minecraft:solid", "offset" to listOf(17, 0, 0))) }
        assertThrows { validate(mapOf("type" to "minecraft:shiny")) }
        assertThrows { validate(mapOf("type" to "minecraft:volume_match", "min" to listOf(1, 0, 0), "max" to listOf(0, 0, 0), "match" to mapOf("type" to "minecraft:true"))) }
        val sulfur = mapOf(
            "items" to emptyList<String>(), "attribute_modifiers" to emptyList<Any>(), "knockback_modifiers" to mapOf("horizontal_power" to 1.0f, "vertical_power" to 1.0f),
            "sound_settings" to mapOf("push_sound_impulse_threshold" to 0.1f, "push_sound_cooldown" to 5.0f),
            "location_based_effects" to (disk(mapOf("type" to "minecraft:solid", "offset" to listOf(0, 17, 0)))["minecraft:location_changed"] as List<*>),
        )
        assertThrows { SyncedSchemas.validate(rl("sulfur_cube_archetype"), sulfur, references) }
    }
}
