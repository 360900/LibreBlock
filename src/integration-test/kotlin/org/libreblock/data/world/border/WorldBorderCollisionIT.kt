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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.Poses
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.physics.parts.CollisionMovementPhysics.collide
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["physics"])
class WorldBorderCollisionIT {

    fun movementSweepClipsAtBorder() {
        val session = createSession(worldSize = 3, light = false)
        val player = createPlayer(session)

        // Fractional edges ±10.25 -> solid face at x = 11
        session.world.border.setSize(20.5)
        player.forceTeleport(Vec3d(10.0, 64.0, 0.0))
        val moved1 = player.physics.collide(Vec3d(1.0, 0.0, 0.0))
        assertEquals(moved1.x, 0.7, 1.0E-7)

        // Integer edges ±10 -> solid face at x = 10
        session.world.border.setSize(20.0)
        player.forceTeleport(Vec3d(9.5, 64.0, 0.0))
        val moved2 = player.physics.collide(Vec3d(1.0, 0.0, 0.0))
        assertEquals(moved2.x, 0.2, 1.0E-7)

        // Already poking through face -> not stopped
        player.forceTeleport(Vec3d(10.9, 64.0, 0.0))
        val moved3 = player.physics.collide(Vec3d(0.5, 0.0, 0.0))
        assertEquals(moved3.x, 0.5, 1.0E-9)
    }

    fun movementSweepClipsAtBorderAtExtremeHeights() {
        val session = createSession(worldSize = 3, light = false)
        val player = createPlayer(session)
        session.world.border.setSize(20.0)
        for (y in listOf(-2048.0, 2046.0)) {
            player.forceTeleport(Vec3d(9.5, y, 0.0))
            val moved = player.physics.collide(Vec3d(1.0, 0.0, 0.0))
            assertEquals(moved.x, 0.2, 1.0E-7, "y=$y")
        }
    }

    fun ledgeExitTestsBorderOverlapFromPlayerPosition() {
        val session = createSession(worldSize = 3, light = false)
        val player = createPlayer(session)
        session.world.border.setSize(20.0) // edges ±10
        player.forceTeleport(Vec3d(9.5, 64.0, 0.0))

        // Moved box x [9.5, 10.1] overlaps beyond x = 10 -> not free
        assertFalse(player.physics().doesNotCollide(Vec3d(0.3, 0.6f.toDouble(), 0.0)))
        // Moved box x [9.4, 10.0] only touches face -> free
        assertTrue(player.physics().doesNotCollide(Vec3d(0.2, 0.6f.toDouble(), 0.0)))
    }

    fun loginPositionSearchRespectsBorder() {
        val session = createSession(worldSize = 3, light = false)
        session.world.dimension = DimensionProperties(minY = -64, height = 384)
        val player = createPlayer(session)
        session.world.border.setSize(20.0) // edges ±10

        // Outside at x = 10.5, overlapping at every y -> ends at maxY = 319
        player.pose = Poses.SNEAKING
        player.forceTeleport(Vec3d(10.5, 64.0, 0.0))
        player.physics().moveToFreeStandingY()
        assertEquals(player.pose, Poses.STANDING)
        assertEquals(player.physics.position.y, 319.0)

        // Inside at x = 9.5 -> free at once, stays at 64
        player.forceTeleport(Vec3d(9.5, 64.0, 0.0))
        player.physics().moveToFreeStandingY()
        assertEquals(player.physics.position.y, 64.0)

        // At or below minY -> not moved
        player.forceTeleport(Vec3d(10.5, -64.0, 0.0))
        player.physics().moveToFreeStandingY()
        assertEquals(player.physics.position.y, -64.0)

        // Above maxY -> not moved
        player.forceTeleport(Vec3d(10.5, 320.0, 0.0))
        player.physics().moveToFreeStandingY()
        assertEquals(player.physics.position.y, 320.0)
    }
}
