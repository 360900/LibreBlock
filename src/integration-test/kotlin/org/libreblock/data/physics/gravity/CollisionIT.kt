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

package org.libreblock.data.physics.gravity

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.PhysicsTestUtil.runTicks
import org.libreblock.data.registries.blocks.GlassTest0
import org.libreblock.data.registries.blocks.SlabTest0
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.parts.CollisionMovementPhysics.collide
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class CollisionIT {

    fun collisionGlass1() {
        val player = createPlayer(createSession(2))
        player.session.world[BlockPosition(0, 4, 0)] = GlassTest0.state
        player.forceTeleport(Vec3d(0.0, 5.0, 0.0))
        player.runTicks(10)
        player.assertPosition(0.0, 5.0, 0.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun collisionGlass2() {
        val player = createPlayer(createSession(2))
        player.session.world[BlockPosition(0, 2, 0)] = GlassTest0.state
        player.forceTeleport(Vec3d(0.0, 5.0, 0.0))
        player.runTicks(10)
        player.assertPosition(0.0, 3.0, 0.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun collisionGlass3() {
        val player = createPlayer(createSession(2))
        player.session.world[BlockPosition(0, 0, 0)] = GlassTest0.state
        player.forceTeleport(Vec3d(0.0, 300.0, 0.0))
        player.runTicks(1000)
        player.assertPosition(0.0, 1.0, 0.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun collisionSlab() {
        val player = createPlayer(createSession(2))
        player.session.world[BlockPosition(0, 0, 0)] = SlabTest0.state
        player.forceTeleport(Vec3d(0.0, 2.0, 0.0))
        player.runTicks(10)
        player.assertPosition(0.0, 0.5, 0.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun collisionWithHighVelocity() {
        val player = createPlayer(createSession(2))
        player.session.world[BlockPosition(0, 1, 0)] = SlabTest0.state
        player.forceTeleport(Vec3d(0.0, 3.0, 0.0))
        player.physics.velocity.put(Vec3d(0.0, -15.0, 0.0))
        player.runTicks(10)
        player.assertPosition(0.0, 1.5, 0.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun collisionWithReallyHighVelocity() {
        val player = createPlayer(createSession(2))
        player.session.world[BlockPosition(0, 1, 0)] = SlabTest0.state
        player.forceTeleport(Vec3d(0.0, 3.0, 0.0))
        player.physics.velocity.put(Vec3d(0.0, -150.0, 0.0))
        player.runTicks(10)
        player.assertPosition(0.0, 1.5, 0.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun `not crashing when already exceeding negative y`() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(0.0, -3000.0, 0.0))
        player.physics.velocity.put(Vec3d(0.0, -150.0, 0.0))
        player.runTicks(10)
    }

    fun `not crashing when exceeding negative y`() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(0.0, -2040.0, 0.0))
        player.physics.velocity.put(Vec3d(0.0, -150.0, 0.0))
        player.runTicks(10)
    }

    fun `not crashing when already exceeding positive y`() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(0.0, 3000.0, 0.0))
        player.physics.velocity.put(Vec3d(0.0, 150.0, 0.0))
        player.runTicks(10)
    }

    fun `not crashing when exceeding positive y`() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(0.0, 2040.0, 0.0))
        player.physics.velocity.put(Vec3d(0.0, 150.0, 0.0))
        player.runTicks(10)
    }

    fun `collides with a boat at extreme heights`() {
        for (y in listOf(-2048.0, 2046.0)) {
            val session = createSession(2)
            val player = createPlayer(session)
            player.forceTeleport(Vec3d(0.5, y, 0.5))
            val boat = Boat.build(session, (session.registries.entityType[minecraft("oak_boat")] ?: session.registries.entityType[Boat])!!, EntityData(session), Vec3d(2.0, y, 0.5), EntityRotation.EMPTY)
            boat.init()
            session.world.entities.add(1, null, boat)
            val moved = player.physics.collide(Vec3d(1.0, 0.0, 0.0))
            assertEquals(moved.x, 0.5125, 1.0E-7, "y=$y")
        }
    }
}
