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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

/** Arrows, throwables and other projectiles a piston pushes onto a bouncing block. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class ProjectileBounceIT {
    private fun state(name: String) = CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default

    private fun PlaySession.entity(name: String, y: Double): Entity {
        registries.parent = CreativeTestUtil.vanilla
        val entity = registries.entityType[minecraft(name)]!!.build(this, Vec3d(0.5, y, 0.5), EntityRotation.EMPTY, EntityData(this), UUID.randomUUID())!!
        entity.init()
        world.entities.add(100, null, entity)
        entity.physics.firstTick = false
        return entity
    }

    private fun on(block: String, name: String, above: Double, water: Boolean = false): Entity {
        val session = world(null)
        for (x in -2..2) for (z in -2..2) {
            session[x, 63, z] = state(block)
            if (water) for (y in 64..66) session[x, y, z] = state("water")
        }
        return session.entity(name, (if (block == "red_bed") 63.5625 else 64.0) + above)
    }

    private fun Entity.pushed(velocity: Double, distance: Double = 0.5): Double {
        physics.velocity.put(Vec3d(0.0, velocity, 0.0))
        physics.pistonMove(Vec3d(0.0, -distance, 0.0), Directions.DOWN)
        return physics.velocity.y
    }

    fun `the formula uses the air drag in air and in water`() {
        for (water in listOf(false, true)) {
            for (arrow in listOf("arrow", "spectral_arrow", "trident")) {
                assertEquals(on("slime_block", arrow, 0.3, water).pushed(-1.0), 0.809564, 1.0E-6, arrow)
                assertEquals(on("red_bed", arrow, 0.3, water).pushed(-1.0), 0.607173, 1.0E-6, arrow)
            }
            for (throwable in listOf("snowball", "ice_ball", "egg", "ender_pearl")) assertEquals(on("slime_block", throwable, 0.3, water).pushed(-1.0), 0.804778, 1.0E-6, throwable)
            for (potion in listOf("splash_potion", "lingering_potion")) assertEquals(on("slime_block", potion, 0.3, water).pushed(-1.0), 0.809564, 1.0E-6, potion)
            assertEquals(on("slime_block", "experience_bottle", 0.3, water).pushed(-1.0), 1.021 * 0.997 * 0.8, 1.0E-6)
        }
        assertEquals(on("slime_block", "llama_spit", 0.3).pushed(-1.0), 0.811957, 1.0E-6)
        for (name in listOf("fireball", "dragon_fireball", "wither_skull")) assertEquals(on("slime_block", name, 0.3).pushed(-1.0), 0.7952, 1.0E-6, name)
        for (name in listOf("wind_charge", "breeze_wind_charge")) assertEquals(on("slime_block", name, 0.45).pushed(-1.0), 0.7952, 1.0E-6, name) // its box starts 0.15 below its position
    }

    fun `a push blocked at once, at the gravity, or without gravity`() {
        assertEquals(on("slime_block", "arrow", 0.0).pushed(-1.0), 0.8, 1.0E-6)
        assertEquals(on("slime_block", "arrow", 0.0).pushed(-0.05), 0.0)
        val arrow = on("slime_block", "arrow", 0.3)
        arrow.data[Entity.NO_GRAVITY_DATA] = true
        assertEquals(arrow.pushed(-1.0), 0.997 * 0.8, 1.0E-6)
    }

    fun `a push sideways or upward only stops the axis`() {
        val session = world(null)
        session[1, 64, 0] = state("slime_block")
        session[0, 65, 0] = state("slime_block")
        val arrow = session.entity("arrow", 64.2)
        arrow.physics.velocity.put(Vec3d(1.0, 1.0, 0.0))
        arrow.physics.pistonMove(Vec3d(0.5, 0.0, 0.0), Directions.EAST)
        assertEquals(arrow.physics.velocity.x, 0.0)
        assertEquals(arrow.physics.velocity.y, 1.0)
        arrow.physics.pistonMove(Vec3d(0.0, 0.5, 0.0), Directions.UP)
        assertEquals(arrow.physics.velocity.y, 0.0)
    }

    private fun PlaySession.ticked(name: String, velocity: Double): Pair<Double, Double> {
        val entity = entity(name, 65.0)
        entity.physics.tickFluids()
        entity.physics.velocity.put(Vec3d(0.0, velocity, 0.0))
        entity.tick()
        return Pair(entity.physics.position.y - 65.0, entity.physics.velocity.y)
    }

    fun `the tick after the bounce`() {
        fun water() = world(null).also { for (x in -2..2) for (y in 63..68) for (z in -2..2) it[x, y, z] = state("water") }
        for ((name, start, air, water) in listOf(
            listOf("arrow", 0.809564, 0.809564 to 0.751468, 0.809564 to 0.435738),
            listOf("trident", 0.809564, 0.809564 to 0.751468, 0.809564 to 0.751468),
            listOf("snowball", 0.804778, 0.767031 to 0.767031, 0.619823 to 0.619823),
        )) {
            for ((session, expected) in listOf(world(null) to air, water() to water)) {
                val (moved, velocity) = session.ticked(name as String, start as Double)
                expected as Pair<*, *>
                assertEquals(moved, expected.first as Double, 1.0E-6, name)
                assertEquals(velocity, expected.second as Double, 1.0E-6, name)
            }
        }
    }

    fun `a moved slime block bounces a stuck arrow, which stays where it is`() {
        val session = world(null)
        session[0, 63, 0] = state("slime_block")
        session[1, 64, 0] = state("stone")
        val arrow = session.entity("arrow", 64.3) as AbstractArrow
        arrow.physics.forceTeleport(Vec3d(0.95, 64.3, 0.5))
        arrow.inGround = true
        val piston = PistonBlockEntity(session, BlockPosition(0, 64, 0), state("moving_piston"))
        piston.setMovement(state("slime_block"), Directions.DOWN, extending = true, source = false, progress = 0.0f)
        session.world.updateTime(session.world.time.age + 1)
        piston.tick()
        assertEquals(arrow.physics.position.y, 64.0, 1.0E-9)
        assertTrue(arrow.inGround)
        assertEquals(arrow.physics.velocity.y, 0.809564, 1.0E-6)
        arrow.tick()
        assertEquals(arrow.physics.position.y, 64.0, 1.0E-9)
        assertEquals(arrow.physics.velocity.y, 0.809564, 1.0E-6)
        session[0, 64, 0] = state("stone")
        arrow.tick()
        assertEquals(arrow.physics.velocity.y, 0.0)
        assertTrue(arrow.inGround)
    }
}
