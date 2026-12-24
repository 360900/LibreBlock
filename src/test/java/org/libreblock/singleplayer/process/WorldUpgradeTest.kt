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

package org.libreblock.singleplayer.process

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldUpgradeTest {

    @Test
    fun `the console lines follow the upgrade`() {
        val started = WorldUpgrade.line("[13:37:45] [ServerMain/INFO]: Starting upgrade for world \"world\"", null)
        assertEquals(WorldUpgrade(), started)
        val progress = WorldUpgrade.line("[13:37:46] [ServerMain/INFO]: Upgrading progress: 25%", started)
        assertEquals(0.25f, progress?.progress)
        val done = WorldUpgrade.line("[13:37:46] [ServerMain/INFO]: Upgrade done for world \"world\"", progress)!!
        assertTrue(done.finished)
        assertFalse(done.failed)
        assertNull(WorldUpgrade.line("[13:37:48] [Server thread/INFO]: Done (0.503s)! For help, type \"help\"", done))
    }

    @Test
    fun `progress never goes back`() {
        assertEquals(0.6f, WorldUpgrade().progress(0.6f).progress(0.55f).progress)
        assertEquals(0.01f, WorldUpgrade().progress(0.01f).progress)
        assertTrue(WorldUpgrade(finished = true).copy(failure = "main data file").failed)
    }

    @Test
    fun `an optimising server tells its chunks in the log`() {
        assertEquals(WorldOptimize(450, 529), WorldOptimize.line("[18:41:22] [ServerMain/INFO]: 85% completed (450 / 529 chunks)..."))
        for (line in listOf("Counting chunks...", "Upgrading all chunks...", "Finishing up upgrading chunks...")) assertNull(WorldOptimize.line("[18:41:22] [ServerMain/INFO]: $line"))
        assertNull(WorldOptimize.line("[18:41:22] [Server thread/INFO]: <Guest> 85% completed (450 / 529 chunks)..."))
        assertEquals(1.0f, WorldOptimize(3, 2).progress)
        assertEquals(0.0f, WorldOptimize(0, 0).progress)
    }
}
