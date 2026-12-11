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
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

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
}
