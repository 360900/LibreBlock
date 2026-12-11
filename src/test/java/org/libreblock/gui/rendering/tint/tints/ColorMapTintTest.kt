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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.DryFoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator

class ColorMapTintTest {
    private val grass = GrassTintCalculator().apply { pixels = IntArray(65536) { it } }

    @Test
    fun `default grass coordinates`() {
        assertEquals(32639, ColorMapTint.index(0.5, 1.0))
        assertEquals(32639, grass.lookupClamped(0.5f, 1.0f))
    }

    @Test
    fun `plains widens the float before truncating`() {
        assertEquals(50 + 173 * 256, ColorMapTint.index(0.8f.toDouble(), 0.4f.toDouble()))
        assertEquals(44338, grass.lookupClamped(0.8f, 0.4f))
    }

    @Test
    fun `cold temperature is clamped`() {
        assertEquals(65535, grass.lookupClamped(-0.7f, 0.9f))
    }

    @Test
    fun `hot dry temperature is clamped`() {
        assertEquals(65280, grass.lookupClamped(2.0f, 0.0f))
    }

    @Test
    fun `index past the pixels gives the fallback`() {
        val foliage = FoliageTintCalculator().apply { pixels = IntArray(1024) }
        assertEquals(0xFF48B518.toInt(), foliage.lookupClamped(0.5f, 1.0f))
        val dry = DryFoliageTintCalculator().apply { pixels = IntArray(0) }
        assertEquals(0xFF5C3C32.toInt(), dry.lookupClamped(0.5f, 1.0f))
        assertEquals(0xFFFF00FF.toInt(), GrassTintCalculator().apply { pixels = IntArray(0) }.lookupClamped(2.0f, 0.0f))
    }
}
