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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.biomes.GrassColorModifiers
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.StemTintCalculator
import org.libreblock.gui.rendering.tint.tints.redstone.RedstoneWireTintCalculator
import kotlin.test.assertEquals

class TerrainTintTest {

    @Test
    fun `colour map indices`() {
        val grass = GrassTintCalculator()
        grass.pixels = IntArray(ColorMapTint.SIZE * ColorMapTint.SIZE) { it }
        assertEquals(44338, grass.lookupClamped(0.8f, 0.4f))
        assertEquals(65280, grass.lookupClamped(2.0f, 0.0f))
        assertEquals(28748, grass.lookupClamped(0.7f, 0.8f))
        assertEquals(32639, grass.standaloneColor().rgb)
    }

    @Test
    fun `dark forest modifier`() {
        assertEquals(0x507A32, GrassColorModifiers.DARK_FOREST.modifyColor(0x79C05A, 0, 0) and 0xFFFFFF)
    }

    @Test
    fun redstone() {
        assertEquals(0x4C0000, RedstoneWireTintCalculator.color(0).rgb)
        assertEquals(0xFF3200, RedstoneWireTintCalculator.color(15).rgb)
    }

    @Test
    fun stems() {
        assertEquals(0x00FF00, StemTintCalculator.color(0).rgb)
        assertEquals(0xE0C71C, StemTintCalculator.color(7).rgb)
    }

    @Test
    fun `blend radius 1 averages by integer division`() {
        val colors = IntArray(9) { if (it < 4) 0x3F76E4 else 0x617B64 }
        assertEquals(0xFF51789C.toInt(), BiomeTintCache.blend(1, 0, 64, 0) { x, _, z -> colors[(z + 1) * 3 + x + 1] })
    }
}
