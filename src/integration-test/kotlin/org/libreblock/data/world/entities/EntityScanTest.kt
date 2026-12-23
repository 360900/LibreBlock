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
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Animal
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.collision.CollisionShape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Work done for every entity or block entity must not look at every other entity. */
@Test(groups = ["world"])
class EntityScanTest {
    private var looks = 0

    private inner class Counted(session: PlaySession, position: Vec3d) : Animal(session, session.registries.entityType[minecraft("pig")]!!, EntityData(session), position, EntityRotation.EMPTY) {
        override val physics: EntityPhysics<*>
            get() {
                looks++
                return super.physics
            }
    }

    private fun session() = createSession(1).apply { registries.parent = CreativeTestUtil.vanilla }

    private fun PlaySession.add(entity: Entity): Entity {
        entity.init()
        world.entities.add(world.entities.size + 100, null, entity)
        return entity
    }

    private fun PlaySession.crowd() = repeat(50) { add(Counted(this, Vec3d(2.0 + it % 10, 64.0, 2.0 + it / 10))) }

    private fun PlaySession.collision(mover: Entity, box: AABB) = CollisionShape(world, EntityCollisionContext(mover, mover.physics, box), box, Vec3d(0.0, -0.1, 0.0), null)

    fun `a moving entity looks only at the entities it can collide with`() {
        val session = session()
        session.crowd()
        val mover = session.add(session.registries.entityType[minecraft("item")]!!.build(session, Vec3d(4.0, 64.0, 4.0), EntityRotation.EMPTY, EntityData(session), null)!!)
        val box = mover.physics.aabb!!
        looks = 0
        assertFalse(session.collision(mover, box).intersects(box))
        assertEquals(looks, 0)

        session.add(session.registries.entityType[minecraft("oak_boat")]!!.build(session, Vec3d(4.0, 64.0, 4.0), EntityRotation.EMPTY, EntityData(session), null)!!)
        assertTrue(session.collision(mover, box).intersects(box))
        assertEquals(looks, 0)
    }

    fun `a boat still collides with pushable entities`() {
        val session = session()
        val boat = session.add(session.registries.entityType[minecraft("oak_boat")]!!.build(session, Vec3d(4.0, 64.0, 4.0), EntityRotation.EMPTY, EntityData(session), null)!!)
        val box = boat.physics.aabb!!
        assertFalse(session.collision(boat, box).intersects(box))
        session.add(Counted(session, Vec3d(4.0, 64.0, 4.0)))
        assertTrue(session.collision(boat, box).intersects(box))
    }

    fun `a spawner looks only at the players`() {
        val session = session()
        session.crowd()
        val position = BlockPosition(3, 64, 3)
        session.world[position] = IT.REGISTRIES.block[minecraft("spawner")]?.states?.default ?: TestBlocks.TestBlock(minecraft("spawner")).states.default
        val spawner = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        looks = 0
        repeat(3) { spawner.tick() }
        assertEquals(looks, 0)
    }
}
