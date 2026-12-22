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

package org.libreblock.data.physics

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** rendering/skins-capes section 6 through the real player tick. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class CloakIT {

    fun `cloak springs from the position before the movement step`() {
        val player = createPlayer(createSession(5))
        player.forceTeleport(Vec3d(4.0, 0.0, -8.0))
        player.forceTick()
        assertEquals(player.cloak.position0, Vec3d.EMPTY)
        assertEquals(player.cloak.position, Vec3d(1.0, 0.0, -2.0))
    }

    fun `cloak snaps on the first tick far from the origin`() {
        val player = createPlayer(createSession(5))
        player.forceTeleport(Vec3d(15.0, 0.0, 2.0))
        player.forceTick()
        assertEquals(player.cloak.position0, Vec3d(15.0, 0.0, 0.0))
        assertEquals(player.cloak.position, Vec3d(15.0, 0.0, 0.5))
    }

    fun `remote player cloak springs from the position before the interpolation step`() {
        val session = createSession(5)
        val player = RemotePlayerEntity(session, session.registries.entityType[PlayerEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Dummy"))
        player.init()
        session.world.entities.add(null, UUID.randomUUID(), player)
        player.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 0.0, 0.0)), null, null)
        player.forceTick()
        assertEquals(player.cloak.position, Vec3d.EMPTY)
        val stepped = player.physics.position.x
        assertTrue(stepped > 0.0)
        player.forceTick()
        assertEquals(player.cloak.position.x, stepped * 0.25, 1.0E-9)
    }

    fun `riding tick decays and then resets bob`() {
        val session = createSession(5)
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(6.0, 5.0, 4.0))
        val vehicle = Pig.build(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(7.0, 6.0, 5.0), EntityRotation.EMPTY)
        vehicle.init()
        player.attachment.vehicle = vehicle
        val physics = player.physics as PlayerPhysics<*>
        physics::bob.forceSet(0.024f)

        player.tickRiding()
        assertEquals(physics.bob0, 0.0144f, 1.0E-7f)
        assertEquals(physics.bob, 0.0f)
    }

    fun `bob targets zero while dead with health left`() {
        val player = createPlayer(createSession(5))
        val physics = player.physics as PlayerPhysics<*>
        physics.onGround = true
        physics.velocity += Vec3d(0.2, 0.0, 0.0)
        player.dead = true
        physics::bob.forceSet(0.04f)
        PlayerPhysics::class.java.getDeclaredMethod("tickBob").apply { isAccessible = true }.invoke(physics)
        assertEquals(physics.bob, 0.024f, 1.0E-7f)
    }

    fun `only the local player accumulates walk distance`() {
        val session = createSession(5)
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(0.5, 200.0, 0.5))
        player.physics.move(Vec3d(1.0, 0.0, 0.0))
        assertEquals(player.physics.walkDistance, 0.6f, 1.0E-6f)
        val pig = Pig.build(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(0.5, 200.0, 0.5), EntityRotation.EMPTY)
        pig.init()
        pig.physics.move(Vec3d(1.0, 0.0, 0.0))
        assertEquals(pig.physics.walkDistance, 0.0f)
    }
}
