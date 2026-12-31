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

package org.libreblock.data.world.border

import de.bixilon.kmath.vec.vec2.d.Vec2d
import org.libreblock.data.entities.entities.player.compass.CompassPosition
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["world"])
class WorldBorderSpawnIT {
    private val overworld = DimensionProperties(minY = -64, height = 384)

    fun spawnOutsideMovesToCentreColumn() {
        val session = createSession(worldSize = 1, dimension = overworld)
        session.world.border.setSize(20.0)
        session.world.chunks[ChunkPosition(0, 0)]!!.heightmaps[4]!![0] = 63 - -64 + 1
        assertEquals(session.world.spawnPosition(BlockPosition(50, 70, 0)), BlockPosition(0, 64, 0))
    }

    fun spawnOutsideWithUnloadedCentreColumn() {
        val session = createSession(worldSize = 0, dimension = overworld)
        session.world.border.center = Vec2d(-0.5, 2.7)
        session.world.border.setSize(20.0)
        assertEquals(session.world.spawnPosition(BlockPosition(50, 70, 0)), BlockPosition(-1, -64, 2))
    }

    fun spawnWithInfiniteCentre() {
        val session = createSession(worldSize = 0, dimension = overworld)
        session.world.border.setSize(100.0)
        session.world.border.center = Vec2d(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        assertEquals(session.world.spawnPosition(BlockPosition(0, 70, 0)), BlockPosition(Int.MAX_VALUE.clampX(), session.world.seaLevel + 1, Int.MIN_VALUE.clampZ()))
    }

    fun spawnInsideIsKept() {
        val session = createSession(worldSize = 0, dimension = overworld)
        session.world.border.setSize(20.0)
        assertEquals(session.world.spawnPosition(BlockPosition(9, 70, -10)), BlockPosition(9, 70, -10))
    }

    fun newLevelSpawn() {
        val session = createSession(worldSize = 0, dimension = overworld)
        assertEquals(CompassPosition().position, BlockPosition(8, 64, 8))
        assertTrue(session.world.border.isInside(CompassPosition().position))
    }
}
