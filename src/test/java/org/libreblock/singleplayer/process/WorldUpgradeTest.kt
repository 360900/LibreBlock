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
}
