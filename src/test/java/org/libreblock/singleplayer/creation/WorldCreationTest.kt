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
import org.libreblock.data.world.gamerule.GameRules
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

    private fun recreation(gameMode: String? = null, generator: Map<*, *>? = null, features: List<String> = listOf("minecraft:vanilla")) =
        WorldRecreation("Old", false, "easy", gameMode, "77", null, features, generator = generator)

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
}
