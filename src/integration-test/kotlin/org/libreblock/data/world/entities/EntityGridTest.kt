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
import org.libreblock.camera.target.TargetHandler
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

@Test(groups = ["entities"])
class EntityGridTest {

    private fun PlaySession.spawn(id: Int, type: String, position: Vec3d): Entity {
        val entity = registries.entityType[minecraft(type)]!!.build(this, position, EntityRotation.EMPTY, null, null)!!.apply { init() }
        world.entities.add(id, null, entity)
        entity.forceTeleport(position)
        return entity
    }

    private fun Random.position() = Vec3d(nextDouble() * 60.0 - 30.0, nextDouble() * 20.0 + 60.0, nextDouble() * 60.0 - 30.0)

    fun `finds what a scan over all entities finds, in its order`() {
        val session = world(null)
        val random = Random(12)
        val types = listOf("pig", "ghast", "arrow", "minecart", "ender_dragon")
        val entities = List(300) { session.spawn(it + 10, types[it % types.size], random.position()) }.toMutableList()
        repeat(200) { round ->
            entities[random.nextInt(entities.size)].forceTeleport(random.position())
            if (round % 10 == 0) session.world.entities.remove(entities.removeAt(random.nextInt(entities.size)))
            val from = random.position()
            val size = if (round % 20 == 0) 200.0 else random.nextDouble() * 6.0
            val area = AABB(from, from + Vec3d(size, size, size))
            assertEquals(session.world.entities.intersecting(area), session.world.entities.snapshot().filter { it.physics.aabb?.intersects(area) == true })
        }
    }

    fun `a type test finds what a filtered scan finds`() {
        val session = world(null)
        val random = Random(7)
        val types = listOf("pig", "arrow", "item", "ender_dragon", "minecart", "fireball", "experience_orb")
        repeat(400) { session.spawn(it + 10, types[random.nextInt(types.size)], random.position()) }
        var found = 0
        repeat(200) {
            val from = random.position()
            val area = AABB(from, from + Vec3d(9.0, 9.0, 9.0))
            val expected = session.world.entities.snapshot().filter { TargetHandler.hittableType(it) && it.physics.aabb?.intersects(area) == true }
            assertEquals(session.world.entities.intersecting(area, TargetHandler::hittableType), expected)
            found += expected.size
        }
        assertTrue(found > 100, "$found")
    }

    /** What a projectile can hit is always of a type that the grid test lets through. */
    fun `the type test never refuses an entity that can be hit`() {
        val session = world(null)
        for ((index, type) in session.registries.entityType.withIndex()) {
            val entity = try { type.build(session, Vec3d(0.5, 70.0, 0.5), EntityRotation.EMPTY, null, null) } catch (_: Throwable) { null } ?: continue
            if (TargetHandler.canBeHitByProjectile(entity) || TargetHandler.canPick(entity)) assertTrue(TargetHandler.hittableType(entity), "$index ${type.identifier}")
        }
    }

    fun `the closest player is found among many others`() {
        val session = world(null)
        repeat(50) { session.spawn(it + 10, "experience_orb", Vec3d(0.5, 70.0, 0.5)) }
        assertEquals(session.world.entities.closestPlayer(Vec3d(0.5, 70.0, 0.5), 8.0), session.world.entities.getClosestInRadius(Vec3d(0.5, 70.0, 0.5), 8.0) { it is org.libreblock.data.entities.entities.player.PlayerEntity })
    }
}
