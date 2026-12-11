/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.title

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Terrain
import org.libreblock.protocol.network.session.play.load.ClientLoadTracker
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldLoadingSpecTest {

    @Test
    fun `chunk status colors`() {
        assertEquals(0xFF545454.toInt(), Terrain.statusColor("empty"))
        assertEquals(0xFF999999.toInt(), Terrain.statusColor("structure_starts"))
        assertEquals(0xFF5F6191.toInt(), Terrain.statusColor("structure_references"))
        assertEquals(0xFF80B252.toInt(), Terrain.statusColor("noise_biomes"))
        assertEquals(0xFF226622.toInt(), Terrain.statusColor("biomes"))
        assertEquals(0xFF303572.toInt(), Terrain.statusColor("terrain"))
        assertEquals(0xFF21C600.toInt(), Terrain.statusColor("features"))
        assertEquals(0xFFCCCCCC.toInt(), Terrain.statusColor("initialize_light"))
        assertEquals(0xFFFFE0A0.toInt(), Terrain.statusColor("light"))
        assertEquals(0xFFF26060.toInt(), Terrain.statusColor("spawn"))
        assertEquals(0xFFFFFFFF.toInt(), Terrain.statusColor("full"))
        assertEquals(0xFF000000.toInt(), Terrain.statusColor(null))
        assertEquals(0xFF000000.toInt(), Terrain.statusColor("carvers"))
    }

    @Test
    fun `local world chunk map`() {
        val map = WorldLoadingSpec.ChunkMap.loading(427, 240)
        assertEquals(35, map.diameter)
        assertEquals(70, map.span)
        assertEquals(WorldLoadingSpec.Cell(-17, -17, 178, 85, 180, 87), map.cell(0, 0))
        assertEquals(WorldLoadingSpec.Cell(17, 17, 246, 153, 248, 155), map.cell(34, 34))
        assertEquals(WorldLoadingSpec.Cell(0, 0, 212, 119, 214, 121), map.cell(17, 17))
        assertEquals(Point(178, 85), Terrain.map(427, 240, WorldLoadingSpec.LOADING_RADIUS))
        val top = Terrain.textTop(240, WorldLoadingSpec.LOADING_RADIUS)
        assertEquals(59, top)
        assertEquals(Point(113, 71), Terrain.bar(427, top))
    }

    @Test
    fun `remote server loading text`() {
        assertEquals(70, Terrain.textTop(240, null))
    }

    @Test
    fun `debug chunk map`() {
        val map = WorldLoadingSpec.ChunkMap.debug(0, 0)
        assertEquals(55, map.diameter)
        assertEquals(273, map.span)
        assertEquals(3, map.markerHalf)
        assertEquals(274, map.diameter * 5 - 1)
        assertTrue(map.marker)
    }

    @Test
    fun `server progress weights`() {
        val progress = WorldLoadingSpec.ServerProgress(121)
        assertEquals(180, progress.total)
        assertEquals(10.0f / 180.0f, progress.progress(0, 121), 1.0e-6f)
        assertEquals(70.0f / 180.0f, progress.progress(60, 121), 1.0e-6f)
        assertEquals(10.0f / 180.0f, progress.progress(5, 0), 1.0e-6f)
        progress.playerChunks()
        assertEquals(131.0f / 180.0f, progress.progress(0, 49), 1.0e-6f)
        assertEquals(1.0f, progress.progress(49, 49), 1.0e-6f)
    }

    @Test
    fun `loading bar smoothing`() {
        val first = Terrain.smooth(0.0f, 1.0f)
        assertEquals(0.2f, first, 1.0e-6f)
        assertEquals(40, Terrain.barFill(first))
        val second = Terrain.smooth(first, 1.0f)
        assertEquals(0.36f, second, 1.0e-6f)
        assertEquals(72, Terrain.barFill(second))
    }

    @Test
    fun `client load tracker waits for the camera chunk`() {
        val tracker = ClientLoadTracker(0, closeDelay = 500)
        tracker.tick(900, true)
        assertEquals(ClientLoadTracker.States.WAITING_FOR_SERVER, tracker.state)
        tracker.chunksLoadStart()
        tracker.tick(1100, false)
        assertEquals(ClientLoadTracker.States.WAITING_FOR_PLAYER_CHUNK, tracker.state)
        tracker.tick(1200, true)
        assertEquals(ClientLoadTracker.States.READY, tracker.state)
        assertEquals(1200, tracker.readyTime)
        assertFalse(tracker.ready(1699))
        assertTrue(tracker.ready(1700))
    }

    @Test
    fun `waiting for the server never times out`() {
        val tracker = ClientLoadTracker(0)
        tracker.tick(120_000, false)
        assertEquals(ClientLoadTracker.States.WAITING_FOR_SERVER, tracker.state)
        tracker.chunksLoadStart()
        tracker.tick(120_050, false)
        assertTrue(tracker.ready(120_050))
    }

    @Test
    fun `player chunk wait times out after 30 seconds`() {
        val tracker = ClientLoadTracker(0)
        tracker.chunksLoadStart()
        tracker.tick(30_000, false)
        assertFalse(tracker.ready(30_000))
        tracker.tick(30_001, false)
        assertTrue(tracker.ready(30_001))
    }

    @Test
    fun `respawn reasons`() {
        val overworld = minecraft("overworld")
        assertEquals(WorldLoadReasons.OTHER, WorldLoadReasons.respawn(true, overworld, WorldLoadReasons.NETHER))
        assertEquals(WorldLoadReasons.NETHER_PORTAL, WorldLoadReasons.respawn(false, overworld, WorldLoadReasons.NETHER))
        assertEquals(WorldLoadReasons.NETHER_PORTAL, WorldLoadReasons.respawn(false, WorldLoadReasons.NETHER, overworld))
        assertEquals(WorldLoadReasons.OTHER, WorldLoadReasons.respawn(false, overworld, minecraft("nether")))
        assertEquals(WorldLoadReasons.END_PORTAL, WorldLoadReasons.respawn(false, WorldLoadReasons.END, overworld))
        assertEquals(WorldLoadReasons.NETHER_PORTAL, WorldLoadReasons.respawn(false, WorldLoadReasons.END, WorldLoadReasons.NETHER))
        assertEquals(WorldLoadReasons.OTHER, WorldLoadReasons.respawn(false, overworld, overworld))
    }
}
