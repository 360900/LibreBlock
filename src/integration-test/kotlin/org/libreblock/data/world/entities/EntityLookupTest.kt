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
package org.libreblock.data.world.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Looking for the entities near one must not ask those far away, or a tick of many costs the square of their number. */
@Test(groups = ["entities"])
class EntityLookupTest {
    private var asked = 0

    /** Counts who asks where it is; every scan over all entities has to. */
    private inner class Watched(session: PlaySession, type: EntityType, position: Vec3d) : LivingEntity(session, type, EntityData(session), position, EntityRotation.EMPTY) {
        override val physics: EntityPhysics<*>
            get() {
                asked++
                return super.physics
            }
    }

    private fun PlaySession.watched(id: Int, position: Vec3d): Entity {
        val entity = Watched(this, registries.entityType[minecraft("pig")]!!, position).apply { init() }
        world.entities.add(id, null, entity)
        entity.forceTeleport(position)
        return entity
    }

    private fun PlaySession.spawn(type: String, position: Vec3d): Entity {
        val entity = registries.entityType[minecraft(type)]!!.build(this, position, EntityRotation.EMPTY, null, null)!!.apply { init() }
        world.entities.add(5, null, entity)
        entity.forceTeleport(position)
        return entity
    }

    private fun crowd(): PlaySession {
        val session = world(null)
        repeat(50) { session.watched(it + 10, Vec3d(-28.0 + it % 5, 70.0, -28.0 + it / 5)) }
        return session
    }

    private fun assertAsksNoneFarAway(type: String) {
        val entity = crowd().spawn(type, Vec3d(8.5, 70.0, 8.5))
        repeat(3) {
            asked = 0
            entity.tick()
            assertEquals(asked, 0, "$type, tick $it")
        }
    }

    fun `a flying arrow`() = assertAsksNoneFarAway("arrow")

    fun `an experience orb looking for a player`() = assertAsksNoneFarAway("experience_orb")

    fun `a moving boat looking for entities in its way`() {
        val session = crowd()
        val boat = session.spawn("boat", Vec3d(8.5, 70.0, 8.5))
        val near = session.watched(200, Vec3d(10.5, 70.0, 8.5))
        asked = 0
        boat.physics.move(Vec3d(3.0, 0.0, 0.0))
        assertTrue(asked in 1..10, "$asked")
        assertTrue(boat.physics.position.x < near.physics.position.x, "${boat.physics.position}")
    }

    fun `the entity under the crosshair`() {
        val session = crowd()
        val near = session.watched(200, Vec3d(8.5, 70.0, 11.0))
        asked = 0
        assertEquals(session.camera.target.candidates(session.player, AABB(Vec3d(6.0, 69.0, 6.0), Vec3d(12.0, 73.0, 14.0))), listOf(near))
        assertTrue(asked in 1..10, "$asked")
    }
}
