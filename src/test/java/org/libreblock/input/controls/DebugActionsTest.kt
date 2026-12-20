/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.controls

import org.junit.jupiter.api.Test
import org.libreblock.data.abilities.Gamemodes
import kotlin.test.assertEquals

class DebugActionsTest {

    @Test
    fun `copy location`() {
        assertEquals("/execute in minecraft:overworld run tp @s 1.50 64.00 -3.25 90.00 0.00", DebugActions.copyLocation("minecraft:overworld", 1.5, 64.0, -3.25, 90.0f, 0.0f))
    }

    @Test
    fun `copy location rounds the exact binary value half up`() {
        assertEquals("1.00", DebugActions.format(1.005))
        assertEquals("10.01", DebugActions.format(10.005))
        assertEquals("0.13", DebugActions.format(0.125))
        assertEquals("-0.13", DebugActions.format(-0.125))
        assertEquals("450.00", DebugActions.format(450.0f.toDouble()))
    }

    @Test
    fun `copy location of a non-finite position does not fail`() {
        assertEquals("NaN", DebugActions.format(Double.NaN))
        assertEquals("/execute in minecraft:overworld run tp @s 1.50 NaN Infinity -Infinity 0.00", DebugActions.copyLocation("minecraft:overworld", 1.5, Double.NaN, Double.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.0f))
    }

    @Test
    fun `spectator switch`() {
        assertEquals(Gamemodes.SPECTATOR, DebugActions.spectatorSwitch(Gamemodes.SURVIVAL, null))
        assertEquals(Gamemodes.SURVIVAL, DebugActions.spectatorSwitch(Gamemodes.SPECTATOR, Gamemodes.SURVIVAL))
        assertEquals(Gamemodes.CREATIVE, DebugActions.spectatorSwitch(Gamemodes.SPECTATOR, null))
    }
}
