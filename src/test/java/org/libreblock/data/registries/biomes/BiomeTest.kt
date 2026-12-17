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

package org.libreblock.data.registries.biomes

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BiomeTest {

    @Test
    fun `26_4 visual attributes`() {
        val biome = Biome.deserialize(
            null, minecraft("plains"), mapOf(
                "effects" to mapOf("water_color" to "#3f76e4"),
                "attributes" to mapOf(
                    "minecraft:visual/sky_color" to "#78a7ff",
                    "minecraft:visual/fog_color" to "#c0d8ff",
                    "minecraft:visual/water_fog_color" to "#232317",
                ),
            )
        )

        assertEquals(RGBColor(0x78A7FF), biome.skyColor)
        assertEquals(RGBColor(0xC0D8FF), biome.fogColor)
        assertEquals(RGBColor(0xFF3F76E4.toInt()), biome.waterColor)
        assertEquals(RGBColor(0x232317), biome.waterFogColor)
    }

    @Test
    fun `missing attributes default to empty and ignore legacy effects`() {
        val biome = Biome.deserialize(null, minecraft("plains"), mapOf("effects" to mapOf("water_color" to "#3f76e4", "sky_color" to 0x78A7FF)))

        assertTrue(biome.attributes.isEmpty())
        assertNull(biome.skyColor)
        assertNull(biome.fogColor)
        assertNull(biome.waterFogColor)
        assertEquals(RGBColor(0xFF3F76E4.toInt()), biome.waterColor)
    }

    @Test
    fun `effects colors and modifiers`() {
        val biome = Biome.deserialize(
            null, minecraft("swamp"), mapOf(
                "temperature" to 0.8f,
                "downfall" to 0.9f,
                "temperature_modifier" to "frozen",
                "effects" to mapOf(
                    "water_color" to 0x3F76E4,
                    "grass_color" to "#112233",
                    "foliage_color" to listOf(1.0f, 0.5f, 0.0f),
                    "dry_foliage_color" to 0x7B5334,
                    "grass_color_modifier" to "swamp",
                ),
            )
        )

        assertEquals(RGBColor(0x3F76E4), biome.waterColor)
        assertEquals(RGBColor(0xFF112233.toInt()), biome.grassColor)
        assertEquals(RGBColor(0xFFFF7F00.toInt()), biome.foliageColor)
        assertEquals(RGBColor(0x7B5334), biome.dryFoliageColor)
        assertEquals(GrassColorModifiers.SWAMP, biome.grassModifier)
        assertEquals(true, biome.frozen)
    }
}
