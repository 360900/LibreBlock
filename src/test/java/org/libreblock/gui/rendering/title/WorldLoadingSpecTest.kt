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
import kotlin.test.assertNull
import kotlin.test.assertSame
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
        assertEquals(Point(178, 85), Terrain.map(427, 240, 17))
        val top = Terrain.textTop(240, 17)
        assertEquals(59, top)
        assertEquals(Point(113, 71), Terrain.bar(427, top))
    }

    @Test
    fun `remote server loading text`() {
        assertEquals(70, Terrain.textTop(240, null))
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
    fun `a frame that found the section is remembered until the next tick`() {
        val tracker = ClientLoadTracker(0)
        assertNull(tracker.frame())
        tracker.chunksLoadStart()
        assertSame(tracker, tracker.frame())
        tracker.compiled()
        assertNull(tracker.frame())
        assertEquals(ClientLoadTracker.States.WAITING_FOR_PLAYER_CHUNK, tracker.state)
        tracker.tick(50, false)
        assertTrue(tracker.ready(50))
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
