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

package org.libreblock.gui.rendering.chunk.entities.renderer.structure

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The structure and test instance bounding box gate takes its spectator test from the local game mode. */
@Test(groups = ["entities"])
class StructureBoxGateTest {

    private fun player(entry: Gamemodes, local: Gamemodes): LocalPlayerEntity {
        val player = createPlayer()
        player.testEntryGamemode(entry)
        player.localGamemode = local
        player.abilities = player.abilities.copy(infiniteMaterials = false)
        player.permissionLevel = 0
        return player
    }

    fun `a local spectator with a survival entry sees the box`() {
        val player = player(Gamemodes.SURVIVAL, Gamemodes.SPECTATOR)
        assertFalse(player.isSpectator)
        assertTrue(StructureBoxRenderer.gameMaster(player))
    }

    fun `a spectator entry with a local survival mode does not see the box`() {
        val player = player(Gamemodes.SPECTATOR, Gamemodes.SURVIVAL)
        assertTrue(player.isSpectator)
        assertFalse(StructureBoxRenderer.gameMaster(player))
    }

    fun `game master blocks still show the box outside spectator`() {
        val player = player(Gamemodes.CREATIVE, Gamemodes.CREATIVE)
        player.abilities = player.abilities.copy(infiniteMaterials = true)
        player.permissionLevel = 2
        assertTrue(StructureBoxRenderer.gameMaster(player))
    }
}
