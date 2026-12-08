/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.dimension.effects.minecraft.OverworldEffects
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["packet"])
class InitializeS2CPTest {

    fun vanilla_1_20_2() {
        val packet = PacketReadingTestUtil.read("initialize/vanilla_1_20_2", "1.20.4", constructor = ::InitializeS2CP)
        assertEquals(packet.gamemode, Gamemodes.SURVIVAL)
        assertEquals(packet.dimensionName, OverworldEffects.identifier)
        assertNull(packet.registries)
    }
}

