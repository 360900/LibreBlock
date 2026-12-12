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

package org.libreblock.gui.rendering.tint.tints

import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.tints.fluid.WaterTintProvider
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.PinkPetalsTintProvider
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Biome colour test vectors (rendering/terrain, Tints) */
@Test(groups = ["rendering"])
class BiomeTintTest {
    private val grass = GrassTintCalculator()
    private val foliage = FoliageTintCalculator()
    private val state by lazy { IT.REGISTRIES.block[minecraft("pink_petals")]!!.states.default }

    private fun biome(name: String, temperature: Float, downfall: Float, effects: Map<String, Any>) = Biome.deserialize(null, minecraft(name), mapOf("temperature" to temperature, "downfall" to downfall, "effects" to effects))

    fun `badlands overrides`() {
        val biome = biome("badlands", 2.0f, 0.0f, mapOf("grass_color" to "#90814d", "foliage_color" to "#9e814d", "water_color" to "#3f76e4"))
        assertEquals(grass.getBlockColor(biome).rgb, 0xFF90814D.toInt())
        assertEquals(foliage.getBlockColor(biome).rgb, 0xFF9E814D.toInt())
    }

    fun swamp() {
        val biome = biome("swamp", 0.8f, 0.9f, mapOf("grass_color_modifier" to "swamp", "foliage_color" to "#6a7039", "water_color" to "#617b64"))
        assertEquals(foliage.getBlockColor(biome).rgb, 0xFF6A7039.toInt())
        assertEquals(WaterTintProvider.getFluidTint(biome, BlockPosition(0, 64, 0)).rgb, 0xFF617B64.toInt())
        val color = grass.getBlockColor(biome, 100, -50).rgb
        assertTrue(color == 0xFF4C763C.toInt() || color == 0xFF6A7039.toInt())
    }

    fun `plains water`() {
        val biome = biome("plains", 0.8f, 0.4f, mapOf("water_color" to "#3f76e4"))
        assertEquals(WaterTintProvider.getFluidTint(biome, BlockPosition(0, 64, 0)).rgb, 0xFF3F76E4.toInt())
    }

    fun `pink petals`() {
        val petals = PinkPetalsTintProvider(grass)
        assertEquals(petals.getBlockTint(state, null, BlockPosition(0, 64, 0), 0).rgb, 0xFFFFFF)
        assertEquals(petals.getBlockTint(state, null, BlockPosition(0, 64, 0), 1), grass.getBlockColor(null))
    }
}
