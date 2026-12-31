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

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.util.json.Jackson
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec ui/world-create, superflat settings and presets (statements 34, 43 and 46). */
class FlatSettingsTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }

    private val overworld = FlatSettings.PRESETS.single { it.id == minecraft("overworld") }.settings
    private fun parse(text: String, base: FlatSettings = FlatSettings.default()) = FlatSettings.parse(text, base)
    private fun layers(settings: FlatSettings) = settings.layers.map { it.block.path to it.height }

    @Test
    fun `default settings write their preset string`() {
        assertEquals("minecraft:bedrock,2*minecraft:dirt,minecraft:grass_block;minecraft:plains", FlatSettings.default().write())
    }

    @Test
    fun `presets write the strings of the table`() {
        assertEquals(9, FlatSettings.PRESETS.size)
        assertEquals("minecraft:bedrock,64*minecraft:deepslate,5*minecraft:stone,5*minecraft:dirt,5*minecraft:gravel,90*minecraft:water;minecraft:deep_ocean", FlatSettings.PRESETS[2].settings.write())
        assertEquals("minecraft:air;minecraft:the_void", FlatSettings.PRESETS.last().settings.write())
        assertEquals("flat_world_preset.minecraft.tunnelers_dream", FlatSettings.PRESETS[1].key)
    }

    @Test
    fun `a parsed string keeps the base's structures and flags`() {
        val result = parse("minecraft:stone", overworld)
        assertEquals(listOf("stone" to 1), layers(result))
        assertEquals(FlatSettings.PLAINS, result.biome)
        assertEquals(overworld.structureSets, result.structureSets)
        assertTrue(result.features)
        assertTrue(result.lakes)
    }

    @Test
    fun `heights and default namespace`() {
        val result = parse("3*stone,dirt;desert")
        assertEquals(listOf("stone" to 3, "dirt" to 1), layers(result))
        assertEquals(minecraft("desert"), result.biome)
        assertEquals(listOf("stone" to 4064), layers(parse("5000*minecraft:stone,minecraft:dirt")))
        assertEquals(listOf("sand" to 5, "stone" to 4059), layers(parse("5*sand,2147483647*stone,3*dirt")))
        assertEquals(listOf("stone" to 0, "dirt" to 1), layers(parse("-2*minecraft:stone,minecraft:dirt")))
        assertEquals(listOf("stone" to 1), layers(parse("minecraft:stone,")))
    }

    @Test
    fun `invalid strings give the default settings`() {
        for (text in listOf(",minecraft:stone", "x*minecraft:stone", "minecraft:Stone", "minecraft:nope", "2*minecraft:stone*x", "")) {
            val result = parse(text, overworld)
            assertEquals(FlatSettings.default().write(), result.write(), text)
            assertEquals(listOf("strongholds", "villages"), result.structureSets)
            assertFalse(result.features)
        }
    }

    @Test
    fun `invalid biomes give plains`() {
        for (text in listOf("minecraft:stone;Bad", "minecraft:stone;minecraft:nope", "minecraft:stone;")) assertEquals(FlatSettings.PLAINS, parse(text).biome, text)
        val extra = parse("minecraft:stone;minecraft:desert;extra")
        assertEquals(listOf("stone" to 1), layers(extra))
        assertEquals(minecraft("desert"), extra.biome)
    }

    @Test
    fun `the server generator settings`() {
        val json = Jackson.MAPPER.readValue(overworld.json(), Map::class.java)
        assertEquals(mapOf("block" to "minecraft:bedrock", "height" to 1), (json["layers"] as List<*>).first())
        assertEquals("minecraft:plains", json["biome"])
        assertEquals(true, json["lakes"])
        assertEquals(listOf("minecraft:villages", "minecraft:mineshafts", "minecraft:pillager_outposts", "minecraft:ruined_portals", "minecraft:strongholds"), json["structure_overrides"])
    }

    @Test
    fun `blocks of disabled features do not parse`() {
        assertTrue(FlatSettings.block(minecraft("stone")))
        assertFalse(FlatSettings.block(minecraft("stone"), setOf(minecraft("trade_rebalance"))))
        assertFalse(FlatSettings.block(minecraft("nope")))
    }
}
