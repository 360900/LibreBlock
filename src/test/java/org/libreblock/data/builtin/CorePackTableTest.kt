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

package org.libreblock.data.builtin

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tables of specs `data/core-pack-world`, `data/core-pack-items`, `data/core-pack-variants` and `data/core-pack-blocks`: counts, order and the entry test vectors. */
class CorePackTableTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        private val COUNTS = mapOf(
            "dimension_type" to 4, "worldgen/biome" to 68, "damage_type" to 51, "chat_type" to 7, "world_clock" to 2, "timeline" to 4,
            "enchantment" to 43, "trim_pattern" to 18, "trim_material" to 11, "banner_pattern" to 43, "painting_variant" to 51, "jukebox_song" to 23, "instrument" to 8, "decorated_pot_pattern" to 23,
            "wolf_variant" to 9, "wolf_sound_variant" to 7, "pig_variant" to 3, "pig_sound_variant" to 3, "frog_variant" to 3, "cat_variant" to 11, "cat_sound_variant" to 2, "cow_variant" to 3,
            "cow_sound_variant" to 2, "chicken_variant" to 3, "chicken_sound_variant" to 2, "zombie_nautilus_variant" to 2, "sulfur_cube_archetype" to 13, "test_environment" to 1, "test_instance" to 1,
            "block_sound_set" to 138, "block_transformer" to 4, "worldgen/block_state_provider" to 8, "dispense_behavior" to 27, "dialog" to 3,
        )
    }

    private fun table(registry: String) = CorePackTable.entries(registry)
    private fun entry(registry: String, path: String) = table(registry)[path] as Map<*, *>
    private fun id(registry: String, path: String) = table(registry).keys.indexOf(path)
    private fun Any?.map() = this as Map<*, *>
    private fun Any?.list() = this as List<*>
    private fun Any?.float() = (this as Number).toFloat()
    private fun translate(key: String, color: String? = null) = listOfNotNull("translate" to key, color?.let { "color" to it }).toMap()
    private fun count(registry: String, predicate: (Map<*, *>) -> Boolean) = table(registry).values.count { predicate(it.map()) }
    private fun Map<*, *>.attributes() = this["attributes"]?.map() ?: emptyMap<Any, Any>()

    @Test
    fun `every synchronized registry has its table with the stated entry count`() {
        assertEquals(SyncedRegistries.IDS.map { it.path }.toSet(), COUNTS.keys)
        for ((registry, count) in COUNTS) assertEquals(count, table(registry).size, registry)
        assertEquals(136 + 220 + 65 + 180, COUNTS.values.sum())
        assertEquals(65, COUNTS.filterKeys { it.endsWith("variant") && it != "painting_variant" || it.startsWith("test_") || it == "sulfur_cube_archetype" }.values.sum())
        assertTrue(table("unknown").isEmpty())
        assertNull(CorePackTable[minecraft("trim_pattern"), minecraft("missing")])
        assertNull(CorePackTable[minecraft("trim_pattern"), org.libreblock.data.registries.identified.ResourceLocation("other", "bolt")])
        assertEquals("minecraft:bolt", CorePackTable[minecraft("trim_pattern"), minecraft("bolt")].map()["asset_id"])
    }

    @Test
    fun `tables are in ascending code unit order of the entry paths`() {
        for (registry in COUNTS.keys) assertEquals(table(registry).keys.sortedWith { a, b -> a.compareTo(b) }, table(registry).keys.toList(), registry)
        assertEquals(listOf("11", "13", "5", "blocks"), table("jukebox_song").keys.take(4))
        fun order(registry: String, vararg paths: String) = table(registry).keys.filter { it in paths }
        assertEquals(listOf("half_horizontal", "half_horizontal_bottom", "half_vertical", "half_vertical_right"), order("banner_pattern", "half_vertical", "half_horizontal_bottom", "half_horizontal", "half_vertical_right"))
        assertEquals(listOf("triangle_top", "triangles_top"), order("banner_pattern", "triangles_top", "triangle_top"))
        assertEquals(listOf("aztec", "aztec2"), order("painting_variant", "aztec2", "aztec"))
        assertEquals(listOf("creator", "creator_music_box"), order("jukebox_song", "creator_music_box", "creator"))
        assertEquals(listOf("mud", "mud_bricks", "muddy_mangrove_roots"), order("block_sound_set", "mud", "muddy_mangrove_roots", "mud_bricks"))
        assertEquals(listOf("nether_wood_hanging_sign", "netherite_block", "netherrack"), order("block_sound_set", "netherite_block", "nether_wood_hanging_sign", "netherrack"))
    }

    @Test
    fun `numeric ids of a server with only the built-in pack`() {
        val ids = mapOf(
            "worldgen/biome" to mapOf("plains" to 42), "damage_type" to mapOf("in_fire" to 21, "in_wall" to 22, "indirect_magic" to 23, "mob_attack" to 28, "mob_attack_no_aggro" to 29),
            "dimension_type" to mapOf("overworld" to 0, "overworld_caves" to 1, "the_end" to 2, "the_nether" to 3), "world_clock" to mapOf("overworld" to 0, "the_end" to 1),
            "enchantment" to mapOf("wind_burst" to 42), "jukebox_song" to mapOf("ward" to 22), "painting_variant" to mapOf("wither" to 50), "instrument" to mapOf("yearn_goat_horn" to 7),
            "wolf_variant" to mapOf("pale" to 3), "cat_variant" to mapOf("jellie" to 4), "banner_pattern" to mapOf("mojang" to 21),
            "block_transformer" to mapOf("axe" to 0, "hoe" to 1, "honeycomb" to 2, "shovel" to 3), "block_sound_set" to mapOf("amethyst_block" to 0, "wool" to 137, "stone" to 120),
        )
        for ((registry, entries) in ids) for ((path, id) in entries) assertEquals(id, id(registry, path), "$registry $path")
    }

    @Test
    fun `known packs`() {
        fun pack(id: String, version: String = "26.4") = KnownPack("minecraft", id, version)
        val repository = KnownPackRepository.of("26.4")
        assertEquals(setOf(pack("core"), pack("minecart_improvements"), pack("redstone_experiments"), pack("trade_rebalance")), repository.packs.keys)
        assertEquals(listOf(pack("core"), pack("trade_rebalance")), repository.select(listOf(pack("core"), pack("trade_rebalance"))))
        assertEquals(listOf(pack("redstone_experiments")), repository.select(listOf(pack("redstone_experiments"))))
        assertEquals(emptyList(), repository.select(listOf(pack("bundle"))))
        assertEquals(emptyList(), repository.select(listOf(pack("core", "26.3"), KnownPack("other", "core", "26.4"))))
        assertEquals(listOf(pack("trade_rebalance"), pack("core")), repository.select(listOf(pack("trade_rebalance"), pack("custom"), pack("core"))))
        assertTrue(KnownPackRepository.of("26.3").packs.isEmpty())

        val arrow = repository.read(listOf(pack("core")), minecraft("damage_type"), minecraft("arrow"))
        assertEquals(arrow, repository.read(listOf(pack("core"), pack("trade_rebalance")), minecraft("damage_type"), minecraft("arrow")))
        assertEquals("arrow", arrow.map()["message_id"])
        assertEquals(0.1f, arrow.map()["exhaustion"].float())
        assertEquals(runCatching { repository.read(listOf(pack("redstone_experiments")), minecraft("worldgen/biome"), minecraft("plains")) }.isFailure, true)
        assertEquals(runCatching { repository.read(emptyList(), minecraft("worldgen/biome"), minecraft("plains")) }.isFailure, true)
        for ((registry, entry) in listOf("painting_variant" to "not_in_pack", "frog_variant" to "tropical", "block_sound_set" to "not_a_set")) {
            assertTrue(runCatching { repository.read(listOf(pack("core")), minecraft(registry), minecraft(entry)) }.isFailure, entry)
        }
    }

    @Test
    fun `required entries are in the pack`() {
        for ((registry, entries) in SyncedRegistries.REQUIRED_ENTRIES) for (entry in entries) assertTrue(entry.path in table(registry.path), "$registry $entry")
        for (type in SyncedRegistries.LOGIN_DAMAGE_TYPES) assertTrue(type.path in table("damage_type"), type.toString())
        assertTrue("plains" in table("worldgen/biome"))
        assertEquals(table("dispense_behavior").keys - SyncedRegistries.REQUIRED_ENTRIES[minecraft("dispense_behavior")]!!.map { it.path }.toSet(), setOf("dropper"))
    }

    @Test
    fun `dimension types`() {
        val overworld = entry("dimension_type", "overworld")
        assertEquals(listOf(-64, 384, 384, true, false, 0.0, 1.0, "minecraft:overworld"), listOf("min_y", "height", "logical_height", "has_skylight", "has_ceiling", "ambient_light", "coordinate_scale", "default_clock").map { overworld[it] })
        assertNull(overworld["skybox"])
        assertNull(overworld["has_fixed_time"])
        assertEquals(8, overworld.attributes().size)
        assertEquals(mapOf("type" to "minecraft:uniform", "min_inclusive" to 0, "max_inclusive" to 7), overworld["monster_spawn_light_level"])
        assertEquals(overworld + ("has_ceiling" to true), entry("dimension_type", "overworld_caves"))

        val nether = entry("dimension_type", "the_nether")
        assertEquals(listOf(0, 256, 128, 8.0, 0.1, "none", "nether", null, false), listOf("min_y", "height", "logical_height", "coordinate_scale", "ambient_light", "skybox", "cardinal_light", "default_clock", "has_skylight").map { nether[it] })
        assertEquals(10, nether.attributes().size)
        assertEquals(4.0, nether.attributes()["minecraft:gameplay/sky_light_level"])
        assertEquals(mapOf("type" to "minecraft:dripping_dripstone_lava"), nether.attributes()["minecraft:visual/default_dripstone_particle"])
        assertEquals(listOf(7, 15), listOf(nether["monster_spawn_light_level"], nether["monster_spawn_block_light_limit"]))

        val end = entry("dimension_type", "the_end")
        assertEquals(listOf(true, true, true, 0.25, "end", "minecraft:the_end"), listOf("has_ender_dragon_fight", "has_skylight", "has_fixed_time", "ambient_light", "skybox", "default_clock").map { end[it] })
        assertEquals(7, end.attributes().size)
        assertEquals(mapOf("default" to mapOf("sound" to "minecraft:music.end", "min_delay" to 6000, "max_delay" to 24000, "replace_current_music" to true)), end.attributes()["minecraft:audio/background_music"])
        assertEquals(listOf("#minecraft:infiniburn_overworld", "#minecraft:infiniburn_nether", "#minecraft:infiniburn_end"), listOf(overworld, nether, end).map { it["infiniburn"] })
        assertEquals(listOf("#minecraft:in_overworld", "#minecraft:in_nether", "#minecraft:in_end"), listOf(overworld, nether, end).map { it["timelines"] })
    }

    @Test
    fun `biomes`() {
        fun music(sound: String) = mapOf("default" to mapOf("sound" to sound, "min_delay" to 12000, "max_delay" to 24000))
        val plains = entry("worldgen/biome", "plains")
        assertEquals(mapOf("has_precipitation" to true, "temperature" to 0.8, "downfall" to 0.4, "effects" to mapOf("water_color" to "#3f76e4"), "attributes" to mapOf("minecraft:visual/sky_color" to "#78a7ff")), plains)

        val swamp = entry("worldgen/biome", "swamp")
        assertEquals(listOf(0.8, 0.9), listOf(swamp["temperature"], swamp["downfall"]))
        assertEquals(mapOf("water_color" to "#617b64", "foliage_color" to "#6a7039", "dry_foliage_color" to "#7b5334", "grass_color_modifier" to "swamp"), swamp["effects"])
        assertEquals(
            mapOf(
                "minecraft:visual/sky_color" to "#78a7ff", "minecraft:visual/water_fog_color" to "#232317", "minecraft:audio/background_music" to music("minecraft:music.overworld.swamp"),
                "minecraft:visual/water_fog_end_distance" to mapOf("modifier" to "multiply", "argument" to 0.85),
            ), swamp.attributes(),
        )

        val frozen = entry("worldgen/biome", "deep_frozen_ocean")
        assertEquals(listOf(0.5, "frozen", mapOf("water_color" to "#3938c9"), mapOf("minecraft:visual/sky_color" to "#7ba4ff")), listOf(frozen["temperature"], frozen["temperature_modifier"], frozen["effects"], frozen["attributes"]))

        val basalt = entry("worldgen/biome", "basalt_deltas")
        assertEquals(listOf(false, 2.0, 0.0), listOf(basalt["has_precipitation"], basalt["temperature"], basalt["downfall"]))
        assertEquals(setOf("minecraft:visual/fog_color", "minecraft:audio/ambient_sounds", "minecraft:audio/background_music", "minecraft:visual/ambient_particles"), basalt.attributes().keys)
        assertEquals("#685f70", basalt.attributes()["minecraft:visual/fog_color"])
        assertEquals(music("minecraft:music.nether.basalt_deltas"), basalt.attributes()["minecraft:audio/background_music"])
        assertEquals(mapOf("modifier" to "append", "argument" to listOf(mapOf("particle" to mapOf("type" to "minecraft:white_ash"), "probability" to 0.118093334))), basalt.attributes()["minecraft:visual/ambient_particles"])
        assertEquals(
            mapOf(
                "loop" to "minecraft:ambient.basalt_deltas.loop", "additions" to listOf(mapOf("sound" to "minecraft:ambient.basalt_deltas.additions", "tick_chance" to 0.0111)),
                "mood" to mapOf("sound" to "minecraft:ambient.basalt_deltas.mood", "tick_delay" to 6000, "block_search_extent" to 8, "offset" to 2.0),
            ), basalt.attributes()["minecraft:audio/ambient_sounds"],
        )

        val pale = entry("worldgen/biome", "pale_garden")
        assertEquals(
            mapOf(
                "minecraft:visual/sky_color" to "#b9b9b9", "minecraft:visual/fog_color" to "#817770", "minecraft:visual/water_fog_color" to "#556980",
                "minecraft:audio/background_music" to emptyMap<String, Any>(), "minecraft:audio/music_volume" to 0.0,
            ), pale.attributes(),
        )
        assertEquals(0.949999988079071, entry("worldgen/biome", "jungle")["temperature"].float().toDouble())
        assertEquals("#90814d", entry("worldgen/biome", "badlands")["effects"].map()["grass_color"])
    }

    @Test
    fun `biome totals`() {
        fun effects(key: String) = count("worldgen/biome") { key in it["effects"].map() }
        fun attribute(key: String) = count("worldgen/biome") { "minecraft:$key" in it.attributes() }
        fun music(predicate: (Map<*, *>) -> Boolean) = count("worldgen/biome") { biome -> biome.attributes()["minecraft:audio/background_music"]?.let { predicate(it.map()) } == true }
        assertEquals(18, count("worldgen/biome") { it["has_precipitation"] == false })
        assertEquals(18, count("worldgen/biome") { it["effects"].map()["water_color"] != "#3f76e4" })
        assertEquals(listOf(68, 8, 5, 7), listOf("water_color", "foliage_color", "dry_foliage_color", "grass_color").map { effects(it) })
        assertEquals(listOf(63, 15, 10, 2, 4), listOf("visual/sky_color", "visual/fog_color", "visual/water_fog_color", "visual/water_fog_end_distance", "visual/ambient_particles").map { attribute(it) })
        assertEquals(setOf("frozen_ocean", "deep_frozen_ocean"), table("worldgen/biome").filterValues { it.map()["temperature_modifier"] == "frozen" }.keys)
        assertEquals(mapOf("dark_forest" to "dark_forest", "mangrove_swamp" to "swamp", "swamp" to "swamp"), table("worldgen/biome").mapValues { it.value.map()["effects"].map()["grass_color_modifier"] }.filterValues { it != null })
        assertEquals(9, music { "underwater" in it })
        assertEquals(5, music { it["default"]?.map()?.get("sound").toString().startsWith("minecraft:music.nether.") })
        assertEquals(1, music { it.isEmpty() })
        assertEquals(29, music { it.keys == setOf("default") && it["default"].map()["sound"].toString().startsWith("minecraft:music.overworld.") })
        assertEquals(24, count("worldgen/biome") { "minecraft:audio/background_music" !in it.attributes() })
        assertEquals(5, attribute("audio/ambient_sounds"))
        assertFalse("minecraft:visual/ambient_particles" in entry("worldgen/biome", "nether_wastes").attributes())
    }

    @Test
    fun `damage types`() {
        assertEquals(mapOf("message_id" to "freeze", "scaling" to "when_caused_by_living_non_player", "exhaustion" to 0.0, "effects" to "freezing"), entry("damage_type", "freeze"))
        assertEquals(mapOf("message_id" to "explosion.player", "scaling" to "always", "exhaustion" to 0.1), entry("damage_type", "player_explosion"))
        val messages = table("damage_type").mapValues { it.value.map()["message_id"] }
        assertEquals(listOf("badRespawnPoint", "outOfWorld", "sulfurCubeHot", "wither"), listOf("bad_respawn_point", "out_of_world", "sulfur_cube_hot", "wither").map { messages[it] })
        assertEquals("inFire", messages["campfire"])
        assertEquals(messages["in_fire"], messages["campfire"])
        assertEquals(messages["on_fire"], messages["unattributed_fireball"])
        assertEquals(listOf("mace_smash", "sonic_boom", "dryout", "fall", "anvil", "player"), listOf("mace_smash", "sonic_boom", "dry_out", "ender_pearl", "falling_anvil", "player_attack").map { messages[it] })
        assertEquals(setOf("mob_attack", "mob_attack_no_aggro", "mob_projectile", "spit", "wind_charge"), messages.filterValues { it == "mob" }.keys)
        assertEquals(4, count("damage_type") { it["scaling"] == "always" })
        assertEquals(listOf(19, 32), listOf(0.0, 0.1).map { exhaustion -> count("damage_type") { it["exhaustion"] == exhaustion } })
        assertEquals<Any?>(mapOf("burning" to 8, "drowning" to 1, "freezing" to 1, "poking" to 1, "thorns" to 1), table("damage_type").values.mapNotNull { it.map()["effects"] }.groupingBy { it }.eachCount())
        assertEquals(mapOf("bad_respawn_point" to "intentional_game_design", "ender_pearl" to "fall_variants", "fall" to "fall_variants"), table("damage_type").mapValues { it.value.map()["death_message_type"] }.filterValues { it != null })
    }

    @Test
    fun `chat types and world clocks`() {
        val outgoing = entry("chat_type", "msg_command_outgoing")
        assertEquals(mapOf("translation_key" to "commands.message.display.outgoing", "parameters" to listOf("target", "content"), "style" to mapOf("color" to "gray", "italic" to true)), outgoing["chat"])
        assertEquals(mapOf("translation_key" to "chat.type.text.narrate", "parameters" to listOf("sender", "content")), outgoing["narration"])
        assertEquals(setOf("msg_command_incoming", "msg_command_outgoing"), table("chat_type").filterValues { "style" in it.map()["chat"].map() }.keys)
        assertTrue(table("chat_type").values.none { "style" in it.map()["narration"].map() })
        assertEquals(listOf("target", "sender", "content"), entry("chat_type", "team_msg_command_incoming")["chat"].map()["parameters"])
        assertEquals(mapOf("overworld" to emptyMap<String, Any>(), "the_end" to emptyMap()), table("world_clock"))
    }

    @Test
    fun `timelines`() {
        val day = entry("timeline", "day")
        val tracks = day["tracks"].map()
        assertEquals(listOf("minecraft:overworld", 24000, 13, 6), listOf(day["clock"], day["period_ticks"], tracks.size, day["time_markers"].map().size))
        assertFalse("minecraft:gameplay/monsters_burn" in tracks)
        assertEquals(mapOf("clock" to "minecraft:overworld"), entry("timeline", "early_game"))
        assertEquals(mapOf("clock" to "minecraft:overworld", "period_ticks" to 24000), entry("timeline", "villager_schedule"))

        val moon = entry("timeline", "moon")
        val phases = moon["tracks"].map()["minecraft:visual/moon_phase"].map()["keyframes"].list().map { it.map() }
        assertEquals(listOf(192000, 1, 8), listOf(moon["period_ticks"], moon["tracks"].map().size, phases.size))
        assertEquals("new_moon", phases.single { it["ticks"] == 96000 }["value"])
        assertEquals((0 until 8).map { it * 24000 }, phases.map { it["ticks"] })

        val counts = tracks.mapValues { it.value.map()["keyframes"].list().size }.mapKeys { it.key.toString().removePrefix("minecraft:") }
        assertEquals(
            mapOf(
                "audio/firefly_bush_sounds" to 2, "gameplay/creaking_active" to 2, "gameplay/sky_light_level" to 4, "visual/cloud_color" to 4, "visual/fog_color" to 4, "visual/moon_angle" to 2, "visual/sky_color" to 4,
                "visual/sky_light_color" to 4, "visual/sky_light_factor" to 4, "visual/star_angle" to 2, "visual/star_brightness" to 12, "visual/sun_angle" to 2, "visual/sunrise_sunset_color" to 32,
            ), counts,
        )
        val bezier = mapOf("cubic_bezier" to listOf(0.362, 0.241, 0.638, 0.759))
        for (angle in listOf("sun", "moon", "star")) {
            val track = tracks["minecraft:visual/${angle}_angle"].map()
            assertEquals(listOf(bezier, null, listOf(6000, 6000)), listOf(track["ease"], track["modifier"], track["keyframes"].list().map { it.map()["ticks"] }))
        }
        assertEquals(listOf(540.0, 180.0), tracks["minecraft:visual/moon_angle"].map()["keyframes"].list().map { it.map()["value"] })
        assertEquals(mapOf("modifier" to "or", "keyframes" to listOf(mapOf("ticks" to 12600, "value" to true), mapOf("ticks" to 23401, "value" to false))), tracks["minecraft:gameplay/creaking_active"])
        assertEquals(listOf("maximum", "multiply", null), listOf("star_brightness", "cloud_color", "sunrise_sunset_color").map { tracks["minecraft:visual/$it"].map()["modifier"] })
        assertEquals(mapOf("ticks" to 13670, "value" to "#ff191926"), tracks["minecraft:visual/cloud_color"].map()["keyframes"].list()[2])
        assertEquals(
            mapOf(
                "minecraft:day" to mapOf("ticks" to 1000, "show_in_commands" to true), "minecraft:midnight" to mapOf("ticks" to 18000, "show_in_commands" to true), "minecraft:night" to mapOf("ticks" to 13000, "show_in_commands" to true),
                "minecraft:noon" to mapOf("ticks" to 6000, "show_in_commands" to true), "minecraft:roll_village_siege" to 18000, "minecraft:wake_up_from_sleep" to 0,
            ), day["time_markers"],
        )
    }

    @Test
    fun `trims, patterns, paintings, songs and instruments`() {
        assertEquals(mapOf("asset_id" to "minecraft:silence", "description" to translate("trim_pattern.minecraft.silence"), "decal" to false), entry("trim_pattern", "silence"))
        assertEquals(mapOf("palette_id" to "minecraft:trim/resin", "description" to translate("trim_material.minecraft.resin", "#FC7812")), entry("trim_material", "resin"))
        assertEquals(mapOf("asset_id" to "minecraft:stripe_downleft", "translation_key" to "block.minecraft.banner.stripe_downleft"), entry("banner_pattern", "stripe_downleft"))
        assertEquals(mapOf("asset_id" to "minecraft:mojang", "translation_key" to "block.minecraft.banner.mojang"), entry("banner_pattern", "mojang"))
        assertEquals(mapOf("asset_id" to "minecraft:arms_up_pottery_pattern"), entry("decorated_pot_pattern", "arms_up"))
        assertEquals(
            mapOf("asset_id" to "minecraft:pond", "width" to 3, "height" to 4, "title" to translate("painting.minecraft.pond.title", "yellow"), "author" to translate("painting.minecraft.pond.author", "gray")),
            entry("painting_variant", "pond"),
        )
        assertEquals(mapOf("asset_id" to "minecraft:earth", "width" to 2, "height" to 2, "title" to translate("painting.minecraft.earth.title", "yellow")), entry("painting_variant", "earth"))
        assertEquals(setOf("earth", "fire", "water", "wind", "wither"), table("painting_variant").filterValues { "author" !in it.map() }.keys)
        val sizes = table("painting_variant").values.groupingBy { it.map()["width"] to it.map()["height"] }.eachCount()
        assertEquals<Any?>(mapOf((1 to 1) to 8, (1 to 2) to 3, (2 to 1) to 5, (2 to 2) to 12, (3 to 3) to 9, (3 to 4) to 2, (4 to 2) to 5, (4 to 3) to 2, (4 to 4) to 5), sizes)
        val creative = table("painting_variant").entries.sortedWith(compareBy({ it.value.map()["width"] as Int * it.value.map()["height"] as Int }, { it.value.map()["width"] as Int })).map { it.key }
        assertTrue(creative.indexOf("graham") < creative.indexOf("courbet"))

        assertEquals(mapOf("sound_event" to "minecraft:music_disc.5", "description" to translate("jukebox_song.minecraft.5"), "length_in_seconds" to 178.0, "comparator_output" to 15), entry("jukebox_song", "5"))
        assertEquals(listOf(11, 73.0), listOf("comparator_output", "length_in_seconds").map { entry("jukebox_song", "creator_music_box")[it] })
        assertEquals(
            mapOf("sound_event" to "minecraft:item.goat_horn.sound.0", "use_duration" to 7.0, "range" to 256.0, "description" to translate("instrument.minecraft.ponder_goat_horn")),
            entry("instrument", "ponder_goat_horn"),
        )
        assertEquals("minecraft:item.goat_horn.sound.7", entry("instrument", "dream_goat_horn")["sound_event"])
        assertEquals((0..7).map { "minecraft:item.goat_horn.sound.$it" }.toSet(), table("instrument").values.map { it.map()["sound_event"] }.toSet())
        assertTrue(table("instrument").values.all { "durability_damage" !in it.map() })
        for (path in table("trim_material").keys) assertEquals("minecraft:trim/$path", entry("trim_material", path)["palette_id"])
        for (path in table("decorated_pot_pattern").keys) assertEquals("minecraft:${path}_pottery_pattern", entry("decorated_pot_pattern", path)["asset_id"])
    }

    @Test
    fun `enchantment definitions`() {
        val thorns = entry("enchantment", "thorns")
        assertEquals(
            listOf(3, 1, 8, listOf("any"), "#minecraft:enchantable/armor", "#minecraft:enchantable/chest_armor", null, translate("enchantment.minecraft.thorns")),
            listOf("max_level", "weight", "anvil_cost", "slots", "supported_items", "primary_items", "exclusive_set", "description").map { thorns[it] },
        )
        val quick = entry("enchantment", "quick_charge")
        assertEquals(listOf(listOf("mainhand", "offhand"), 3, mapOf("base" to 12, "per_level_above_first" to 20), mapOf("base" to 50, "per_level_above_first" to 0)), listOf("slots", "max_level", "min_cost", "max_cost").map { quick[it] })
        val fortune = entry("enchantment", "fortune")
        assertEquals(listOf(null, "#minecraft:exclusive_set/mining"), listOf(fortune["effects"], fortune["exclusive_set"]))
        assertEquals(listOf(42, 18, 5), listOf("effects", "exclusive_set", "primary_items").map { key -> count("enchantment") { key in it } })
        assertEquals(mapOf("minecraft:prevent_armor_change" to emptyMap<String, Any>()), entry("enchantment", "binding_curse")["effects"])
        assertEquals(mapOf("minecraft:prevent_equipment_drop" to emptyMap<String, Any>()), entry("enchantment", "vanishing_curse")["effects"])

        fun cost(path: String, key: String, level: Int) = entry("enchantment", path)[key].map().let { it["base"] as Int + it["per_level_above_first"] as Int * (level - 1) }
        assertEquals(listOf(34, 45), listOf(cost("protection", "min_cost", 4), cost("protection", "max_cost", 4)))
        assertEquals(listOf(52, 50), listOf(cost("quick_charge", "min_cost", 3), cost("quick_charge", "max_cost", 3)))
        assertEquals(listOf(1, 25, 25), listOf(entry("enchantment", "mending")["max_level"], cost("mending", "min_cost", 1), entry("enchantment", "mending")["min_cost"].map()["per_level_above_first"]))

        val keys = table("enchantment").values.flatMap { it.map()["effects"]?.map()?.keys ?: emptySet() }.toSet()
        assertEquals(30, keys.size)
        assertFalse("minecraft:mob_experience" in keys)
        assertEquals(setOf("aqua_affinity", "blast_protection", "depth_strider", "efficiency", "fire_protection", "respiration", "sweeping_edge", "swift_sneak"), table("enchantment").filterValues { "minecraft:attributes" in (it.map()["effects"]?.map() ?: emptyMap<Any, Any>()) }.keys)
        assertEquals(mapOf("id" to "minecraft:frosted_ice", "properties" to mapOf("age" to "0")), entry("enchantment", "frost_walker")["effects"].map()["minecraft:location_changed"].list()[0].map()["effect"].map()["block_state"])
        assertEquals(9.999999747378752E-6, entry("enchantment", "soul_speed")["effects"].map()["minecraft:tick"].list()[0].map()["requirements"].map()["predicate"].map()["minecraft:movement"].map()["horizontal_speed"].map()["min"])
        assertEquals(listOf("enchanted", "effect", "requirements"), entry("enchantment", "looting")["effects"].map()["minecraft:equipment_drops"].list()[0].map().keys.toList())
    }

    @Test
    fun `animal variants`() {
        fun wolf(stem: String) = mapOf("wild" to "minecraft:entity/wolf/$stem", "tame" to "minecraft:entity/wolf/${stem}_tame", "angry" to "minecraft:entity/wolf/${stem}_angry")
        assertEquals(mapOf("assets" to wolf("wolf"), "baby_assets" to wolf("wolf").mapValues { "${it.value}_baby" }), entry("wolf_variant", "pale"))
        assertEquals("minecraft:entity/wolf/wolf_woods_angry_baby", entry("wolf_variant", "woods")["baby_assets"].map()["angry"])
        assertEquals(1, table("wolf_variant").values.count { it.map()["assets"].map()["wild"] == "minecraft:entity/wolf/wolf" })
        assertEquals(mapOf("model" to "normal", "asset_id" to "minecraft:entity/pig/pig_warm", "baby_asset_id" to "minecraft:entity/pig/pig_warm_baby"), entry("pig_variant", "warm"))
        assertEquals(mapOf("model" to "warm", "asset_id" to "minecraft:entity/cow/cow_warm", "baby_asset_id" to "minecraft:entity/cow/cow_warm_baby"), entry("cow_variant", "warm"))
        assertEquals(mapOf("model" to "cold", "asset_id" to "minecraft:entity/chicken/chicken_cold", "baby_asset_id" to "minecraft:entity/chicken/chicken_cold_baby"), entry("chicken_variant", "cold"))
        assertEquals("normal", entry("chicken_variant", "warm")["model"])
        assertEquals(mapOf("asset_id" to "minecraft:entity/frog/frog_temperate"), entry("frog_variant", "temperate"))
        assertEquals(mapOf("asset_id" to "minecraft:entity/cat/cat_british_shorthair", "baby_asset_id" to "minecraft:entity/cat/cat_british_shorthair_baby"), entry("cat_variant", "british_shorthair"))
        assertEquals(mapOf("model" to "warm", "asset_id" to "minecraft:entity/nautilus/zombie_nautilus_coral"), entry("zombie_nautilus_variant", "warm"))
        assertEquals(mapOf("model" to "normal", "asset_id" to "minecraft:entity/nautilus/zombie_nautilus"), entry("zombie_nautilus_variant", "temperate"))
        for (registry in listOf("pig_variant", "cow_variant", "chicken_variant", "frog_variant")) assertEquals(listOf("cold", "temperate", "warm"), table(registry).keys.toList(), registry)
    }

    @Test
    fun `sound variants`() {
        fun sounds(registry: String, path: String, group: String) = entry(registry, path)[group].map()
        assertEquals(listOf("minecraft:entity.wolf_puglin.growl", "minecraft:entity.wolf.step"), listOf("growl_sound", "step_sound").map { sounds("wolf_sound_variant", "puglin", "adult_sounds")[it] })
        assertEquals("minecraft:entity.baby_wolf.step", sounds("wolf_sound_variant", "puglin", "baby_sounds")["step_sound"])
        assertEquals("minecraft:entity.wolf.whine", sounds("wolf_sound_variant", "classic", "adult_sounds")["whine_sound"])
        assertEquals(listOf("minecraft:entity.pig_mini.eat", "minecraft:entity.pig.step"), listOf("eat_sound", "step_sound").map { sounds("pig_sound_variant", "mini", "adult_sounds")[it] })
        assertEquals("minecraft:entity.baby_pig.eat", sounds("pig_sound_variant", "mini", "baby_sounds")["eat_sound"])
        assertEquals(listOf("minecraft:entity.cat_royal.stray_ambient", "minecraft:entity.cat_royal.beg_for_food"), listOf("stray_ambient_sound", "beg_for_food_sound").map { sounds("cat_sound_variant", "royal", "adult_sounds")[it] })
        assertEquals("minecraft:entity.baby_cat.purreow", sounds("cat_sound_variant", "royal", "baby_sounds")["purreow_sound"])
        assertEquals("minecraft:entity.cow_moody.step", entry("cow_sound_variant", "moody")["step_sound"])
        assertEquals("minecraft:entity.chicken_picky.step", sounds("chicken_sound_variant", "picky", "adult_sounds")["step_sound"])
        assertEquals("minecraft:entity.baby_chicken.hurt", sounds("chicken_sound_variant", "picky", "baby_sounds")["hurt_sound"])
        val fields = mapOf("wolf_sound_variant" to 7, "pig_sound_variant" to 5, "cat_sound_variant" to 9, "chicken_sound_variant" to 4)
        for ((registry, count) in fields) for (variant in table(registry).values) assertEquals(listOf(count, count), listOf("adult_sounds", "baby_sounds").map { variant.map()[it].map().size }, registry)
        assertTrue(table("cow_sound_variant").values.all { it.map().keys == setOf("ambient_sound", "hurt_sound", "death_sound", "step_sound") })
        assertEquals(setOf("minecraft:entity.wolf.step"), table("wolf_sound_variant").values.map { it.map()["adult_sounds"].map()["step_sound"] }.toSet())
        assertEquals(2, table("chicken_sound_variant").values.map { it.map()["adult_sounds"].map()["step_sound"] }.toSet().size)
    }

    @Test
    fun `sulfur cube archetypes and tests`() {
        fun modifier(path: String, record: Int) = entry("sulfur_cube_archetype", path)["attribute_modifiers"].list()[record - 1]
        assertEquals(mapOf("attribute" to "minecraft:bounciness", "id" to "minecraft:slow_sliding_add_bounciness", "amount" to 0.10000000149011612, "operation" to "add_value"), modifier("slow_sliding", 3))
        assertEquals(mapOf("attribute" to "minecraft:friction_modifier", "id" to "minecraft:sticky_mul_friction_modifier", "amount" to 1.0, "operation" to "add_multiplied_total"), modifier("sticky", 4))
        assertEquals(
            mapOf("attribute" to "minecraft:explosion_knockback_resistance", "id" to "minecraft:high_resistance_add_explosion_knockback_resistance", "amount" to 0.699999988079071, "operation" to "add_value"),
            modifier("high_resistance", 2),
        )
        assertEquals(listOf("minecraft:light_mul_air_drag_modifier", 0.7999999523162842), listOf("id", "amount").map { modifier("light", 5).map()[it] })
        assertTrue(table("sulfur_cube_archetype").values.all { it.map()["attribute_modifiers"].list().size == 5 })

        val regular = entry("sulfur_cube_archetype", "regular")
        assertEquals(listOf("#minecraft:sulfur_cube_archetype/regular", true, mapOf("horizontal_power" to 0.4125, "vertical_power" to 0.09)), listOf("items", "buoyant", "knockback_modifiers").map { regular[it] })
        assertEquals(
            mapOf("hit_sound" to "minecraft:entity.sulfur_cube.regular.hit", "push_sound" to "minecraft:entity.sulfur_cube.regular.push", "push_sound_impulse_threshold" to 0.2, "push_sound_cooldown" to 0.5),
            regular["sound_settings"],
        )
        assertEquals(listOf(null, null, null), listOf("explosion", "contact_damage", "location_based_effects").map { regular[it] })
        val cold = entry("sulfur_cube_archetype", "cold")
        assertEquals(listOf("minecraft:entity.sulfur_cube.fast_sliding.hit", "minecraft:entity.sulfur_cube.fast_sliding.push"), listOf("hit_sound", "push_sound").map { cold["sound_settings"].map()[it] })
        assertEquals(mapOf("id" to "minecraft:frosted_ice", "properties" to mapOf("age" to "0")), cold["location_based_effects"].list().single().map()["effect"].map()["block_state"])
        assertEquals(listOf(3.0, 1.0, listOf(0, -1, 0)), listOf("radius", "height", "offset").map { cold["location_based_effects"].list().single().map()["effect"].map()[it] })
        assertEquals(mapOf("power" to 3, "causes_fire" to false, "fuse" to 120), entry("sulfur_cube_archetype", "explosive")["explosion"])
        assertEquals(mapOf("damage_type" to "minecraft:sulfur_cube_hot", "amount" to 1.0, "attribute_to_source" to false), entry("sulfur_cube_archetype", "hot")["contact_damage"])
        assertEquals(0.9125, entry("sulfur_cube_archetype", "fast_flat")["knockback_modifiers"].map()["horizontal_power"])
        assertEquals(0x3DB851EC, regular["knockback_modifiers"].map()["vertical_power"].float().toRawBits())
        assertEquals(0x3ED33333, regular["knockback_modifiers"].map()["horizontal_power"].float().toRawBits())
        assertEquals(listOf("explosive", "hot", "cold"), listOf("explosion", "contact_damage", "location_based_effects").map { key -> table("sulfur_cube_archetype").filterValues { key in it.map() }.keys.single() })

        assertEquals(mapOf("type" to "minecraft:all_of", "definitions" to emptyList<Any>()), entry("test_environment", "default"))
        assertEquals(
            mapOf("type" to "minecraft:function", "function" to "minecraft:always_pass", "environment" to "minecraft:default", "structure" to "minecraft:empty", "max_ticks" to 1, "setup_ticks" to 1, "required" to false),
            entry("test_instance", "always_pass"),
        )
    }

    @Test
    fun `block sound sets`() {
        fun regular(path: String) = listOf("break", "step", "place", "hit", "fall").associate { "${it}_sound" to "minecraft:block.$path.$it" }
        assertEquals(regular("stone"), entry("block_sound_set", "stone"))
        assertEquals("minecraft:block.packed_mud.hit", entry("block_sound_set", "packed_mud")["hit_sound"])
        assertEquals(regular("anvil") + ("volume" to 0.3), entry("block_sound_set", "anvil"))
        assertEquals(regular("metal") + ("pitch" to 1.5), entry("block_sound_set", "metal"))
        assertEquals(regular("wool") + ("break_sound" to mapOf("sound_id" to "minecraft:block.fire.extinguish")), entry("block_sound_set", "fire"))
        assertEquals(regular("dried_ghast") - "place_sound" - "hit_sound", entry("block_sound_set", "dried_ghast"))
        assertEquals(regular("big_dripleaf") + ("place_sound" to "minecraft:block.lily_pad.place"), entry("block_sound_set", "lily_pad"))
        assertEquals(regular("stone") + mapOf("break_sound" to "minecraft:block.nether_wart.break", "place_sound" to "minecraft:item.nether_wart.plant"), entry("block_sound_set", "nether_wart"))
        assertEquals(regular("decorated_pot") + ("break_sound" to "minecraft:block.decorated_pot.shatter"), entry("block_sound_set", "decorated_pot_cracked"))
        assertEquals(setOf("break_sound", "place_sound"), entry("block_sound_set", "cactus_flower").keys)
        assertEquals(setOf("break_sound", "place_sound"), entry("block_sound_set", "red_shrub").keys)
        for (path in listOf("resin", "shelf_mushroom")) assertEquals(regular(path) - "hit_sound", entry("block_sound_set", path), path)
        assertEquals(119, table("block_sound_set").count { (path, set) -> set == regular(path) })
        assertEquals(setOf("anvil", "metal"), table("block_sound_set").filterValues { "volume" in it.map() || "pitch" in it.map() }.keys)
    }

    private fun rules(entry: String, record: Int) = table("block_transformer")[entry].list()[record - 1].map()["block_state_provider"].map()["rules"].list().map { it.map() }
    private fun copies(entry: String, record: Int, rule: Int) = rules(entry, record)[rule - 1].let { it["if_true"].map()["blocks"] to it["then"].map()["source"].map()["id"] }

    @Test
    fun `block transformers`() {
        val counts = table("block_transformer").mapValues { (path, records) -> records.list().indices.map { rules(path, it + 1).size } }
        assertEquals(mapOf("axe" to listOf(25, 39, 3, 3, 52, 4, 4), "hoe" to listOf(2, 1), "honeycomb" to listOf(52, 4, 4), "shovel" to listOf(1)), counts)
        assertEquals(listOf(130, 3, 60, 1), counts.values.map { it.sum() })
        assertEquals(listOf(13, 194), listOf(counts.values.sumOf { it.size }, counts.values.sumOf { it.sum() }))
        assertEquals("minecraft:exposed_cut_copper_slab" to "minecraft:cut_copper_slab", copies("axe", 2, 10))
        assertEquals("minecraft:waxed_chiseled_copper" to "minecraft:chiseled_copper", copies("axe", 5, 17))
        assertEquals("minecraft:waxed_copper_lantern" to "minecraft:copper_lantern", copies("axe", 5, 45))
        assertEquals("minecraft:exposed_copper" to "minecraft:waxed_exposed_copper", copies("honeycomb", 1, 2))
        assertEquals("minecraft:oak_log" to "minecraft:stripped_oak_log", copies("axe", 1, 2))
        assertEquals("minecraft:bamboo_block" to "minecraft:stripped_bamboo_block", copies("axe", 1, 25))
        assertEquals("minecraft:weathered_copper_bulb" to "minecraft:waxed_weathered_copper_bulb", rules("honeycomb", 1).map { it["if_true"].map()["blocks"] to it["then"].map()["source"].map()["id"] }.single { it.first == "minecraft:weathered_copper_bulb" })
        assertEquals(listOf("minecraft:copper_block" to "minecraft:waxed_copper_block", "minecraft:oxidized_copper" to "minecraft:waxed_oxidized_copper"), listOf(copies("honeycomb", 1, 1), copies("honeycomb", 1, 4)))
        assertEquals(listOf("minecraft:exposed_copper" to "minecraft:copper_block", "minecraft:oxidized_copper_chest" to "minecraft:weathered_copper_chest"), listOf(copies("axe", 2, 1), copies("axe", 3, 3)))
        assertEquals(mapOf("id" to "minecraft:stripped_oak_log", "properties" to mapOf("axis" to "y")), rules("axe", 1)[1]["then"].map()["source"])

        for ((path, records) in table("block_transformer")) for (record in records.list()) {
            assertEquals(1, record.map()["item_damage_per_use"], path)
            val provider = record.map()["block_state_provider"].map()
            assertEquals(listOf("minecraft:rule_based", null), listOf(provider["type"], provider["fallback"]), path)
        }
        fun record(entry: String, record: Int) = table("block_transformer")[entry].list()[record - 1].map() - "block_state_provider" - "item_damage_per_use"
        assertEquals<Any?>(mapOf("sound" to "minecraft:item.axe.strip"), record("axe", 1))
        assertEquals<Any?>(mapOf("sound" to "minecraft:item.axe.scrape", "particle" to "scrape", "consume_on_use" to false, "transform_type" to "copper_chest", "update_from_neighbors" to false), record("axe", 3))
        assertEquals<Any?>(mapOf("sound" to "minecraft:item.axe.wax_off", "particle" to "wax_off", "consume_on_use" to false, "update_from_neighbors" to false), record("axe", 7))
        assertEquals<Any?>(mapOf("sound" to "minecraft:item.honeycomb.wax_on", "particle" to "wax_on"), record("honeycomb", 1))
        assertEquals<Any?>(mapOf("sound" to "minecraft:item.hoe.till", "disallowed_faces" to listOf("down")), record("hoe", 1))
        assertEquals<Any?>(mapOf("sound" to "minecraft:item.hoe.till", "loot" to "minecraft:till/rooted_dirt", "drop_strategy" to "clicked_face"), record("hoe", 2))
        assertEquals<Any?>(mapOf("sound" to "minecraft:item.shovel.flatten", "disallowed_faces" to listOf("down")), record("shovel", 1))

        val air = mapOf("type" to "minecraft:matching_block_tag", "offset" to listOf(0, 1, 0), "tag" to "minecraft:air")
        fun all(first: Map<String, Any>) = mapOf("type" to "minecraft:all_of", "predicates" to listOf(first, air))
        assertEquals(
            listOf(
                mapOf("if_true" to all(mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:turns_into_farmland")), "then" to mapOf("id" to "minecraft:farmland", "properties" to mapOf("moisture" to "0"))),
                mapOf("if_true" to all(mapOf("type" to "minecraft:matching_blocks", "blocks" to "minecraft:coarse_dirt")), "then" to mapOf("id" to "minecraft:dirt")),
            ), rules("hoe", 1),
        )
        assertEquals(listOf(mapOf("if_true" to mapOf("type" to "minecraft:matching_blocks", "blocks" to "minecraft:rooted_dirt"), "then" to mapOf("id" to "minecraft:dirt"))), rules("hoe", 2))
        assertEquals(listOf(mapOf("if_true" to all(mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:turns_into_dirt_path")), "then" to mapOf("id" to "minecraft:dirt_path"))), rules("shovel", 1))
        for (path in listOf("axe", "honeycomb")) for (record in table("block_transformer")[path].list().indices) {
            val clicked = rules(path, record + 1).map { it["if_true"].map()["blocks"] }
            assertEquals(clicked.size, clicked.toSet().size, "$path $record")
        }
    }

    @Test
    fun `block state providers`() {
        val noise = mapOf("base_amplitude" to 0.955388882960065, "base_octave" to 0)
        assertEquals(
            mapOf(
                "type" to "minecraft:noise_threshold", "seed" to 2345, "noise" to noise, "scale" to 0.005, "threshold" to -0.8, "high_chance" to 0.33333334, "default_state" to "minecraft:dandelion",
                "low_states" to listOf("orange_tulip", "red_tulip", "pink_tulip", "white_tulip").map { "minecraft:$it" }, "high_states" to listOf("poppy", "azure_bluet", "oxeye_daisy", "cornflower").map { "minecraft:$it" },
            ), entry("worldgen/block_state_provider", "flower_plain"),
        )
        assertEquals(
            mapOf(
                "type" to "minecraft:randomized_int", "property" to "age", "values" to mapOf("type" to "minecraft:uniform", "min_inclusive" to 0, "max_inclusive" to 4),
                "source" to mapOf("id" to "minecraft:mangrove_propagule", "properties" to mapOf("age" to "0", "hanging" to "true", "stage" to "0", "waterlogged" to "false")),
            ), entry("worldgen/block_state_provider", "mangrove_propagule"),
        )
        val forest = entry("worldgen/block_state_provider", "flower_flower_forest")
        assertEquals(listOf("minecraft:noise", 2345, noise, 0.020833334, 11), listOf(forest["type"], forest["seed"], forest["noise"], forest["scale"], forest["states"].list().size))
        val meadow = entry("worldgen/block_state_provider", "flower_meadow")
        assertEquals(listOf(noise + ("base_octave" to -3), noise + ("base_octave" to -10), listOf(1, 3), 1.0, 1.0, 8), listOf(meadow["noise"], meadow["slow_noise"], meadow["variety"], meadow["scale"], meadow["slow_scale"], meadow["states"].list().size))
        assertEquals(
            listOf(mapOf("data" to "minecraft:cave_vines_plant", "weight" to 4), mapOf("data" to mapOf("id" to "minecraft:cave_vines_plant", "properties" to mapOf("berries" to "true")), "weight" to 1)),
            entry("worldgen/block_state_provider", "cave_vines_body")["entries"],
        )
        val head = entry("worldgen/block_state_provider", "cave_vines_head")
        assertEquals(listOf("age", mapOf("type" to "minecraft:uniform", "min_inclusive" to 23, "max_inclusive" to 25), "minecraft:weighted"), listOf(head["property"], head["values"], head["source"].map()["type"]))
        assertEquals(mapOf("id" to "minecraft:cave_vines", "properties" to mapOf("age" to "0", "berries" to "true")), head["source"].map()["entries"].list()[1].map()["data"])
        assertEquals(
            listOf(mapOf("if_true" to mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:beneath_tree_podzol_replaceable"), "then" to mapOf("id" to "minecraft:podzol", "properties" to mapOf("snowy" to "false")))),
            entry("worldgen/block_state_provider", "podzol_beneath_tree")["rules"],
        )
        assertEquals(
            listOf(mapOf("if_true" to mapOf("type" to "minecraft:not", "predicate" to mapOf("type" to "minecraft:matching_block_tag", "tag" to "minecraft:cannot_replace_below_tree_trunk")), "then" to mapOf("id" to "minecraft:dirt"))),
            entry("worldgen/block_state_provider", "soil_beneath_tree")["rules"],
        )
    }

    @Test
    fun `dispense behaviors and dialogs`() {
        fun types(path: String) = table("dispense_behavior")[path].list().map { it.map()["type"] }
        assertEquals(listOf("minecraft:equip_sulfur_cube", "minecraft:spawn_tnt"), types("tnt"))
        assertEquals(listOf("minecraft:spawn_golem_from_carved_pumpkin", "minecraft:equip_sulfur_cube", "minecraft:equip"), types("carved_pumpkin"))
        assertEquals(
            listOf(
                mapOf(
                    "type" to "minecraft:shoot_projectile", "offset" to listOf(0.0, 0.0, 0.0), "scale" to 1.0, "uncertainty" to 6.6666665, "power" to 1.0,
                    "sound" to mapOf("sound" to "minecraft:entity.blaze.shoot", "volume" to 2.0, "pitch" to mapOf("type" to "minecraft:trapezoid", "min" to 0.8, "max" to 1.2, "plateau" to 0.0)),
                ),
            ), table("dispense_behavior")["fire_charge"],
        )
        assertEquals(listOf(mapOf("type" to "minecraft:transform_block", "transformer" to "minecraft:honeycomb"), mapOf("type" to "minecraft:drop_item")), table("dispense_behavior")["honeycomb"])
        assertEquals(listOf(mapOf("type" to "minecraft:shoot_projectile", "offset" to listOf(0.0, 0.1, 0.0), "scale" to 0.699999988079071, "uncertainty" to 6.0, "power" to 1.1)), table("dispense_behavior")["default_projectile"])
        val rocket = table("dispense_behavior")["firework_rocket"].list().single().map()
        assertEquals(listOf(0.5000099999997474, 1.0, 0.5, mapOf("sound" to "minecraft:entity.firework_rocket.shoot", "volume" to 1.0, "pitch" to 1.2)), listOf("scale", "uncertainty", "power", "sound").map { rocket[it] })
        assertEquals(mapOf("type" to "minecraft:uniform", "min_inclusive" to 0.33333334, "max_exclusive" to 0.5), table("dispense_behavior")["wind_charge"].list().single().map()["sound"].map()["pitch"])
        assertEquals(setOf("default_projectile", "fire_charge", "firework_rocket", "thrown_potion", "wind_charge"), table("dispense_behavior").filterValues { behaviors -> behaviors.list().any { it.map()["type"] == "minecraft:shoot_projectile" } }.keys)

        fun dialog(path: String, type: String, dialogs: String?) = listOfNotNull(
            "type" to type, "title" to translate("menu.$path.title"), "external_title" to translate("menu.$path"), dialogs?.let { "dialogs" to it },
            "button_width" to 310, "columns" to 1, "exit_action" to mapOf("label" to translate("gui.back"), "width" to 200),
        ).toMap()
        assertEquals(dialog("custom_options", "minecraft:dialog_list", "#minecraft:pause_screen_additions"), entry("dialog", "custom_options"))
        assertEquals(dialog("quick_actions", "minecraft:dialog_list", "#minecraft:quick_actions"), entry("dialog", "quick_actions"))
        assertEquals(dialog("server_links", "minecraft:server_links", null), entry("dialog", "server_links"))
    }
}
