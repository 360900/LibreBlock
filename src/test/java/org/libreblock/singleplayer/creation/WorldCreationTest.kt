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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.singleplayer.CreationSettings
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.creation.WorldCreation.Companion.AMPLIFIED
import org.libreblock.singleplayer.creation.WorldCreation.Companion.DEBUG
import org.libreblock.singleplayer.creation.WorldCreation.Companion.FLAT
import org.libreblock.singleplayer.creation.WorldCreation.Companion.LARGE_BIOMES
import org.libreblock.singleplayer.creation.WorldCreation.Companion.NORMAL
import org.libreblock.singleplayer.creation.WorldCreation.Companion.SINGLE_BIOME
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of spec ui/world-create statements 3, 15 to 22, 39, 76 to 85. */
class WorldCreationTest {
    private fun creation(recreation: WorldRecreation? = null) = WorldCreation("New World", recreation) { 99L }

    private fun recreation(gameMode: String? = null, generator: Map<*, *>? = null, features: List<String> = listOf("minecraft:vanilla"), dimensions: Map<String, Map<*, *>> = emptyMap()) =
        WorldRecreation("Old", false, "easy", gameMode, "77", null, features, generator = generator, dimensions = dimensions)

    private fun noise(type: String, settings: String, source: Map<*, *>) = mapOf("type" to type, "generator" to mapOf("type" to "minecraft:noise", "settings" to settings, "biome_source" to source))

    private fun vanillaDimensions() = linkedMapOf(
        WorldCreation.OVERWORLD to noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:overworld")),
        WorldCreation.NETHER to noise("minecraft:the_nether", "minecraft:nether", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether")),
        WorldCreation.END to noise("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:the_end")),
    )

    @Test
    fun `allow commands follows creative until pressed`() {
        val state = creation()
        assertFalse(state.allowCommands)
        state.cycleMode(false)
        state.cycleMode(false)
        assertEquals(WorldCreation.Mode.CREATIVE, state.mode)
        assertTrue(state.allowCommands)
        state.toggleAllowCommands()
        assertFalse(state.allowCommands)
        state.cycleMode(false)
        assertFalse(state.allowCommands)
        state.cycleMode(false)
        state.cycleMode(false)
        assertEquals(WorldCreation.Mode.CREATIVE, state.mode)
        assertFalse(state.allowCommands)
    }

    @Test
    fun `hardcore forces values and keeps the choices`() {
        val state = creation()
        state.difficulty = "peaceful"
        state.bonusChest = true
        state.cycleMode(false)
        assertTrue(state.hardcore)
        assertEquals("hard", state.effectiveDifficulty)
        assertFalse(state.difficultyActive)
        assertFalse(state.allowCommands)
        assertFalse(state.allowCommandsActive)
        assertFalse(state.effectiveBonusChest)
        assertFalse(state.bonusChestActive)
        state.cycleMode(false)
        assertEquals(WorldCreation.Mode.CREATIVE, state.mode)
        assertEquals("peaceful", state.effectiveDifficulty)
        assertTrue(state.difficultyActive)
        assertTrue(state.effectiveBonusChest)
    }

    @Test
    fun `debug mode shows the chosen difficulty after hardcore`() {
        val state = creation()
        state.difficulty = "peaceful"
        state.cycleMode(false)
        assertTrue(state.hardcore)
        assertFalse(state.difficultyActive)
        assertEquals("hard", state.effectiveDifficulty)
        state.selectWorldType(DEBUG)
        assertFalse(state.hardcore)
        assertTrue(state.difficultyActive)
        assertEquals("peaceful", state.effectiveDifficulty)
        assertEquals("spectator", state.shownMode)
        state.selectWorldType(NORMAL)
        assertTrue(state.hardcore)
        assertFalse(state.difficultyActive)
        assertEquals("hard", state.effectiveDifficulty)
    }

    @Test
    fun `debug mode forces and deactivates`() {
        val state = creation()
        state.selectWorldType(DEBUG)
        assertEquals("spectator", state.shownMode)
        assertFalse(state.modeActive)
        assertTrue(state.allowCommands)
        assertFalse(state.allowCommandsActive)
        assertFalse(state.effectiveStructures)
        assertFalse(state.structuresActive)
        assertFalse(state.effectiveBonusChest)
        assertFalse(state.bonusChestActive)
        assertFalse(state.customizeActive)
        assertTrue(state.difficultyActive)
    }

    @Test
    fun `debug creation ignores the choices`() {
        val state = creation()
        state.difficulty = "hard"
        state.cycleWorldType(back = false, alternate = true)
        repeat(4) { state.cycleWorldType(back = false, alternate = true) }
        assertEquals(DEBUG, state.worldType)
        val world = state.world("New World")
        assertEquals("Spectator", world.gameMode)
        assertEquals("Peaceful", world.difficulty)
        assertTrue(world.allowCommands)
        assertFalse(world.hardcore)
        assertEquals(listOf("vanilla"), world.creation!!.enabledPacks)
        assertEquals(emptyList(), world.creation!!.disabledPacks)
        assertEquals(mapOf("minecraft:advance_time" to false), world.creation!!.gameRules)
        assertEquals(DEBUG.toString(), world.creation!!.levelType)
    }

    @Test
    fun `world type cycling`() {
        val state = creation()
        state.cycleWorldType(back = false, alternate = false)
        assertEquals(FLAT, state.worldType)
        state.cycleWorldType(back = true, alternate = false)
        state.cycleWorldType(back = true, alternate = false)
        assertEquals(SINGLE_BIOME, state.worldType)
        state.cycleWorldType(back = false, alternate = false)
        assertEquals(NORMAL, state.worldType)

        repeat(3) { state.cycleWorldType(back = false, alternate = false) }
        assertEquals(AMPLIFIED, state.worldType)
        state.cycleWorldType(back = false, alternate = true)
        assertEquals(SINGLE_BIOME, state.worldType)
        state.cycleWorldType(back = false, alternate = true)
        assertEquals(DEBUG, state.worldType)
        state.cycleWorldType(back = false, alternate = false)
        assertEquals(FLAT, state.worldType)
    }

    @Test
    fun `customize is active for superflat and single biome`() {
        val state = creation()
        assertFalse(state.customizeActive)
        state.selectWorldType(FLAT)
        assertTrue(state.customizeActive)
        state.selectWorldType(SINGLE_BIOME)
        assertTrue(state.customizeActive)
        assertEquals(FlatSettings.PLAINS, state.biome())
        assertEquals("generator.minecraft.single_biome_surface", WorldCreation.typeKey(state.worldType))
        assertEquals("generator.custom", WorldCreation.typeKey(null))
    }

    @Test
    fun `superflat removals survive switching the world type away and back`() {
        val state = creation()
        state.selectWorldType(FLAT)
        val settings = state.flatSettings()
        assertSame(state.flatPreset, settings)
        settings.layers.removeAt(1)
        state.selectWorldType(LARGE_BIOMES)
        state.selectWorldType(FLAT)
        assertEquals(listOf("bedrock", "grass_block"), state.flatSettings().layers.map { it.block.path })
    }

    @Test
    fun `a pack reload renews the shared superflat settings`() {
        val state = creation()
        state.selectWorldType(FLAT)
        state.flatSettings().layers.removeAt(1)
        state.reloaded(WorldCreation.DEFAULT_CONFIGURATION)
        assertEquals(listOf("bedrock", "grass_block"), state.flatSettings().layers.map { it.block.path })
        state.selectWorldType(LARGE_BIOMES)
        state.selectWorldType(FLAT)
        assertEquals(FlatSettings.default().write(), state.flatSettings().write())
    }

    @Test
    fun `a pack reload finds the world type again or selects the first one`() {
        val odd = ResourceLocation("test", "odd")
        val types = WorldCreation.Types(listOf(odd, FLAT, NORMAL), listOf(odd, FLAT, NORMAL, WorldCreation.DEBUG))
        val state = creation()
        state.reloaded(WorldCreation.DEFAULT_CONFIGURATION, types)
        assertEquals(NORMAL, state.worldType)
        assertEquals(2, state.worldTypeIndex)
        state.cycleWorldType(false, true)
        assertEquals(WorldCreation.DEBUG, state.worldType)
        state.reloaded(WorldCreation.DEFAULT_CONFIGURATION, types)
        assertTrue(state.debug)
        assertEquals(odd, state.nextWorldType(true))
        state.selectWorldType(FLAT)
        val settings = state.flatSettings()
        state.reloaded(WorldCreation.DEFAULT_CONFIGURATION, types)
        assertSame(settings, state.flatSettings())
        state.selectWorldType(LARGE_BIOMES)
        state.reloaded(WorldCreation.DEFAULT_CONFIGURATION, types)
        assertEquals(odd, state.worldType)
        assertEquals(0, state.worldTypeIndex)
        assertEquals("test:odd", state.world("Odd").creation!!.levelType)
        val custom = creation(recreation(generator = mapOf("type" to "test:generator")))
        custom.reloaded(WorldCreation.DEFAULT_CONFIGURATION, types)
        assertEquals(null, custom.worldType)
        assertEquals(WorldCreation.Overworld.Custom, custom.overworld)
    }

    @Test
    fun `an empty world type list keeps the current type`() {
        val empty = WorldCreation.Types(emptyList(), emptyList())
        val opened = creation()
        opened.selectWorldType(LARGE_BIOMES)
        opened.loaded(empty)
        val reloaded = creation()
        reloaded.selectWorldType(LARGE_BIOMES)
        reloaded.reloaded(WorldCreation.DEFAULT_CONFIGURATION, empty)
        for (state in listOf(opened, reloaded)) for (alternate in listOf(false, true)) for (back in listOf(false, true)) {
            state.cycleWorldType(back, alternate)
            assertEquals(LARGE_BIOMES, state.worldType)
            assertEquals(LARGE_BIOMES, state.nextWorldType(alternate))
        }
    }

    @Test
    fun `an untouched screen creates the default world`() {
        val world = creation().world("New World")
        assertEquals("New World", world.name)
        assertEquals("Survival", world.gameMode)
        assertEquals("Normal", world.difficulty)
        assertFalse(world.hardcore)
        assertFalse(world.allowCommands)
        assertEquals("99", world.seed)
        val settings = world.creation!!
        assertEquals("minecraft:normal", settings.levelType)
        assertEquals(listOf("vanilla"), settings.enabledPacks)
        assertEquals(listOf("minecart_improvements", "redstone_experiments", "trade_rebalance"), settings.disabledPacks)
        assertTrue(settings.generateStructures)
        assertFalse(settings.bonusChest)
        assertEquals(emptyMap(), settings.gameRules)
        assertEquals(emptyMap(), settings.dimensions)
        assertEquals(58, creation().rules.size)
        assertEquals(setOf(minecraft("vanilla")), creation().configuration.features)
    }

    @Test
    fun `level names are trimmed and may be empty`() {
        val state = creation()
        state.name = "  Castle  "
        assertEquals("Castle", state.world("Castle").name)
        state.name = "   "
        assertEquals("", state.world("New World").name)
    }

    @Test
    fun `changed game rules and a superflat world are handed on`() {
        val state = creation()
        state.rules = state.rules + (GameRules[minecraft("keep_inventory")]!! to true) + (GameRules[minecraft("random_tick_speed")]!! to 7)
        state.selectWorldType(FLAT)
        val settings = state.world("Flat").creation!!
        assertEquals(mapOf("minecraft:keep_inventory" to true, "minecraft:random_tick_speed" to 7), settings.gameRules)
        assertEquals("minecraft:flat", settings.levelType)
        assertEquals(FlatSettings.default().json(), settings.generatorSettings)
    }

    @Test
    fun `the minecart rule exists only with its feature`() {
        val state = creation()
        val speed = GameRules[minecraft("max_minecart_speed")]!!
        assertFalse(speed in state.rules)
        state.reloaded(WorldCreation.DataConfiguration(listOf("vanilla", "minecart_improvements"), emptyList(), setOf(minecraft("vanilla"), minecraft("minecart_improvements"))))
        assertEquals(8, state.rules[speed])
        state.rules = state.rules + (speed to 100)
        state.reloaded(WorldCreation.DEFAULT_CONFIGURATION)
        assertFalse(speed in state.rules)
    }

    @Test
    fun `recreation picks the game mode, world type and settings`() {
        assertEquals(listOf(WorldCreation.Mode.SURVIVAL, WorldCreation.Mode.SURVIVAL, WorldCreation.Mode.HARDCORE), listOf(WorldRecreation.gameMode(false, 2), WorldRecreation.gameMode(false, 3), WorldRecreation.gameMode(true, 0)).map { creation(recreation(it)).mode })
        val amplified = creation(recreation(generator = mapOf("type" to "minecraft:noise", "settings" to "minecraft:amplified")))
        assertEquals(NORMAL, amplified.worldType)
        assertEquals(WorldCreation.Overworld.Noise(NORMAL), amplified.overworld)
        assertEquals("77", amplified.seedText)
        assertEquals(77L, amplified.seed)
        assertEquals("easy", amplified.difficulty)
        assertEquals(false, amplified.allowCommandsChoice)

        val flat = creation(recreation(generator = mapOf("type" to "minecraft:flat", "settings" to mapOf("layers" to listOf(mapOf("block" to "minecraft:stone", "height" to 5)), "biome" to "minecraft:desert", "lakes" to 1.toByte()))))
        assertEquals(FLAT, flat.worldType)
        assertEquals("5*minecraft:stone;minecraft:desert", flat.flatSettings().write())
        assertTrue(flat.flatSettings().lakes)

        assertEquals(DEBUG, creation(recreation(generator = mapOf("type" to "minecraft:debug"))).worldType)
        val custom = creation(recreation(generator = mapOf("type" to "other:generator")))
        assertNull(custom.worldType)
        assertFalse(custom.worldTypeActive)
    }

    @Test
    fun `the warning rule`() {
        assertFalse(creation().warns(false))
        assertTrue(creation().warns(true))
        val fresh = creation()
        fresh.configuration = WorldCreation.DataConfiguration(listOf("vanilla", "trade_rebalance"), emptyList(), setOf(minecraft("vanilla"), minecraft("trade_rebalance")))
        assertFalse(fresh.warns(false))
        assertTrue(creation(recreation(features = listOf("minecraft:vanilla", "minecraft:trade_rebalance"))).warns(false))
    }

    @Test
    fun `saved dimensions are ordered and flat and single biome update the overworld generator`() {
        val valid = vanillaDimensions()
        val saved = linkedMapOf<String, Map<*, *>>(
            "custom:dimension" to mapOf("type" to "custom:type", "generator" to mapOf("type" to "custom:generator")),
            WorldCreation.END to valid[WorldCreation.END]!!,
            WorldCreation.OVERWORLD to mapOf("type" to "minecraft:overworld", "generator" to mapOf("type" to "minecraft:noise", "settings" to "minecraft:overworld")),
            WorldCreation.NETHER to valid[WorldCreation.NETHER]!!,
        )
        val flatSettings = mapOf("layers" to listOf(mapOf("block" to "minecraft:stone", "height" to 3)), "biome" to "minecraft:desert")
        val flat = creation(recreation(generator = mapOf("type" to "minecraft:flat", "settings" to flatSettings), dimensions = saved))
        assertEquals(listOf(WorldCreation.OVERWORLD, WorldCreation.NETHER, WorldCreation.END, "custom:dimension"), flat.dimensions.keys.toList())
        val flatGenerator = flat.dimensions[WorldCreation.OVERWORLD]!!["generator"] as Map<*, *>
        assertEquals("minecraft:flat", flatGenerator["type"])
        assertEquals(flat.flatSettings().data(), flatGenerator["settings"])
        assertTrue(WorldCreation.vanillaLike(valid))

        flat.overworld = WorldCreation.Overworld.Fixed(minecraft("desert"))
        val fixedGenerator = flat.dimensions[WorldCreation.OVERWORLD]!!["generator"] as Map<*, *>
        assertEquals("minecraft:noise", fixedGenerator["type"])
        assertEquals("minecraft:overworld", fixedGenerator["settings"])
        assertEquals(mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert"), fixedGenerator["biome_source"])
        assertEquals(saved[WorldCreation.NETHER], flat.dimensions[WorldCreation.NETHER])
        assertTrue(creation().dimensions.isEmpty())
        assertTrue(creation().also { it.selectWorldType(FLAT) }.dimensions.isEmpty())
    }

    @Test
    fun `vanilla-like dimensions`() {
        val valid = vanillaDimensions()
        assertTrue(WorldCreation.vanillaLike(valid))
        assertFalse(WorldCreation.vanillaLike(valid - WorldCreation.OVERWORLD))
        assertFalse(WorldCreation.vanillaLike(valid - WorldCreation.NETHER))
        assertFalse(WorldCreation.vanillaLike(valid - WorldCreation.END))
        assertFalse(WorldCreation.vanillaLike(valid + ("custom:dimension" to valid[WorldCreation.OVERWORLD]!!)))
        val caves = valid + (WorldCreation.OVERWORLD to valid[WorldCreation.OVERWORLD]!!.toMutableMap().also { it["type"] = "minecraft:overworld_caves" })
        assertTrue(WorldCreation.vanillaLike(caves))
        val badOverworld = valid + (WorldCreation.OVERWORLD to noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:large_biomes")))
        assertFalse(WorldCreation.vanillaLike(badOverworld))
        val badNether = valid + (WorldCreation.NETHER to noise("minecraft:the_nether", "minecraft:overworld", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether")))
        assertFalse(WorldCreation.vanillaLike(badNether))
        val badEnd = valid + (WorldCreation.END to noise("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:fixed", "biome" to "minecraft:plains")))
        assertFalse(WorldCreation.vanillaLike(badEnd))
    }

    @Test
    fun `recreation keeps custom dimensions only where the world type allows it`() {
        val saved = LinkedHashMap<String, Map<*, *>>()
        saved.putAll(vanillaDimensions())
        saved[WorldCreation.NETHER] = noise("minecraft:the_nether", "minecraft:custom_nether", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:custom"))
        saved["custom:dimension"] = mapOf("type" to "custom:type", "generator" to mapOf("type" to "custom:generator"))

        val flatSettings = mapOf("layers" to listOf(mapOf("block" to "minecraft:stone", "height" to 3)), "biome" to "minecraft:desert")
        val flat = creation(recreation(generator = mapOf("type" to "minecraft:flat", "settings" to flatSettings), dimensions = saved))
        assertEquals(FLAT, flat.worldType)
        assertEquals("3*minecraft:stone;minecraft:desert", flat.flatSettings().write())
        assertEquals(saved[WorldCreation.NETHER], flat.dimensions[WorldCreation.NETHER])
        assertEquals(saved["custom:dimension"], flat.dimensions["custom:dimension"])
        assertEquals("minecraft:flat", ((flat.dimensions[WorldCreation.OVERWORLD]!!["generator"]) as Map<*, *>)["type"])

        val custom = creation(recreation(generator = mapOf("type" to "custom:generator"), dimensions = saved))
        assertNull(custom.worldType)
        assertEquals(saved, custom.dimensions)

        val amplified = creation(recreation(generator = mapOf("type" to "minecraft:noise", "settings" to "minecraft:amplified"), dimensions = saved))
        assertEquals(NORMAL, amplified.worldType)
        assertTrue(amplified.dimensions.isEmpty())

        val reset = creation(recreation(generator = mapOf("type" to "custom:generator"), dimensions = saved))
        reset.selectWorldType(FLAT)
        assertTrue(reset.dimensions.isEmpty())
    }

    @Test
    fun `creation settings carry the dimensions to a fresh recreation`() {
        val saved = vanillaDimensions()
        val state = creation(recreation(generator = mapOf("type" to "custom:generator"), dimensions = saved))
        val world = state.world("Saved")
        assertEquals(saved, world.creation!!.dimensions)
        val fresh = WorldRecreation.fresh(world)
        assertEquals(saved, fresh.dimensions)
        assertEquals("minecraft:noise", fresh.generator!!["type"])

        val flatState = creation(recreation(generator = mapOf("type" to "minecraft:flat", "settings" to mapOf("layers" to listOf(mapOf("block" to "minecraft:stone", "height" to 2)), "biome" to "minecraft:plains")), dimensions = saved))
        val flatWorld = flatState.world("Flat")
        assertEquals(flatState.dimensions, flatWorld.creation!!.dimensions)
        assertEquals("minecraft:flat", WorldRecreation.fresh(flatWorld).generator!!["type"])
    }

    @Test
    fun `worlds the properties cannot express carry their dimensions for the level data`() {
        val single = creation().also { it.selectWorldType(SINGLE_BIOME); it.overworld = WorldCreation.Overworld.Fixed(minecraft("desert")) }.world("Desert").creation!!
        assertEquals(CreationFiles.singleBiome(minecraft("desert")), single.dimensions)
        assertTrue(single.writesLevel())
        assertTrue(creation(recreation(generator = mapOf("type" to "custom:generator"), dimensions = vanillaDimensions())).world("Custom").creation!!.writesLevel())
        assertFalse(creation().world("Normal").creation!!.writesLevel())
        assertFalse(creation().also { it.selectWorldType(FLAT) }.world("Flat").creation!!.writesLevel())
        assertFalse(creation(recreation(generator = mapOf("type" to "minecraft:flat"), dimensions = vanillaDimensions())).world("Flat").creation!!.writesLevel())
    }

    private fun flatRecreation(change: (LinkedHashMap<String, Map<*, *>>) -> Unit): CreationSettings {
        val dimensions = LinkedHashMap<String, Map<*, *>>(vanillaDimensions()).also(change)
        return creation(recreation(generator = mapOf("type" to "minecraft:flat"), dimensions = dimensions)).world("Flat").creation!!
    }

    @Test
    fun `a flat re-create writes the level data whenever the flat properties cannot make its dimensions`() {
        val caves = flatRecreation { it[WorldCreation.OVERWORLD] = it[WorldCreation.OVERWORLD]!! + ("type" to "minecraft:overworld_caves") }
        assertEquals("minecraft:overworld_caves", caves.dimensions[WorldCreation.OVERWORLD]!!["type"])
        assertEquals("minecraft:flat", (caves.dimensions[WorldCreation.OVERWORLD]!!["generator"] as Map<*, *>)["type"])
        assertTrue(caves.writesLevel())
        assertTrue(flatRecreation { it[WorldCreation.NETHER] = noise("minecraft:the_nether", "minecraft:nether", mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert")) }.writesLevel())
        assertTrue(flatRecreation { it[WorldCreation.END] = noise("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:fixed", "biome" to "minecraft:the_void")) }.writesLevel())
        assertTrue(flatRecreation { it["test:extra"] = noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert")) }.writesLevel())
        assertTrue(flatRecreation { it.remove(WorldCreation.END) }.writesLevel())
        assertFalse(flatRecreation { }.writesLevel())
    }

    @Test
    fun `the creation settings keep the enabled features`() {
        val state = creation(recreation(features = listOf("minecraft:vanilla", "minecraft:trade_rebalance")))
        assertEquals(listOf("minecraft:vanilla", "minecraft:trade_rebalance"), state.world("Features").creation!!.features)
        assertEquals(listOf("minecraft:vanilla"), creation().world("Vanilla").creation!!.features)
    }

    @Test
    fun `a flat re-create keeps the structure sets in every saved form`() {
        fun recreated(sets: Any?): Map<String, Any?> {
            val settings = mapOf("layers" to emptyList<Any>()) + if (sets == null) emptyMap() else mapOf("structure_overrides" to sets)
            return creation(recreation(generator = mapOf("type" to "minecraft:flat", "settings" to settings))).flatSettings().data()
        }
        assertEquals(listOf("mypack:towers", "minecraft:villages"), recreated(listOf("mypack:towers", "minecraft:villages"))["structure_overrides"])
        assertEquals(listOf("minecraft:villages"), recreated("minecraft:villages")["structure_overrides"])
        assertEquals("#mypack:towers", recreated("#mypack:towers")["structure_overrides"])
        assertEquals(emptyList<String>(), recreated(emptyList<String>())["structure_overrides"])
        assertFalse("structure_overrides" in recreated(null))
    }

    @Test
    fun `superflat uses the loaded flat preset`() {
        val state = creation()
        val opened = FlatSettings(mutableListOf(FlatLayer(minecraft("stone"), 3)))
        state.loaded(WorldCreation.Types.DEFAULT, opened)
        state.selectWorldType(FLAT)
        assertSame(opened, state.flatSettings())
        val reloaded = FlatSettings(mutableListOf(FlatLayer(minecraft("dirt"), 3)))
        state.reloaded(WorldCreation.DEFAULT_CONFIGURATION, flat = reloaded)
        state.selectWorldType(FLAT)
        assertSame(reloaded, state.flatSettings())
    }
}
