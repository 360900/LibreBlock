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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class PistonPushSpecIT {
    private class Half : Random() {
        override fun nextFloat() = 0.5f
        override fun nextDouble() = 0.5
        override fun nextInt(bound: Int) = 1
    }

    private fun PlaySession.entity(name: String, position: Vec3d): Entity {
        val identifier = minecraft(name)
        val type = registries.entityType[identifier] ?: EntityType(identifier, null, 1.375f, 0.5625f, factory = DefaultEntityFactories[identifier]!!)
        val entity = type.build(this, position, EntityRotation.EMPTY, EntityData(this), UUID.randomUUID())!!
        entity.init()
        world.entities.add(world.entities.size + 100, null, entity)
        entity.physics.firstTick = false
        entity.random = Half()
        return entity
    }

    private fun PlaySession.particles(): LevelEventTestUtil.Recorder {
        val (particles, _) = LevelEventTestUtil.setup(this)
        spawn(3.5, 74.0, 3.5)
        for (id in listOf("bubble", "splash")) if (registries.particleType[minecraft(id)] == null) registries.particleType.add(null, ParticleType(minecraft(id)))
        return particles
    }

    private fun LevelEventTestUtil.Recorder.of(id: String) = spawns.filter { it.type == minecraft(id) }

    /** Ticks a piston in the cell (3, 64, 3) whose [moved] block comes from the cell behind it. */
    private fun PlaySession.push(moved: String, facing: Directions, ticks: Int = 1) {
        val piston = PistonBlockEntity(this, BlockPosition(3, 64, 3), state("moving_piston"))
        piston.setMovement(state(moved), facing, extending = true, source = false, progress = 0.0f)
        repeat(ticks) {
            world.updateTime(world.time.age + 1)
            piston.tick()
        }
    }

    private fun Entity.assertVelocity(x: Double, y: Double, z: Double, margin: Double = 1.0E-12) {
        assertEquals(physics.velocity.x, x, margin, "x")
        assertEquals(physics.velocity.y, y, margin, "y")
        assertEquals(physics.velocity.z, z, margin, "z")
    }

    fun `a remote cow pushed into water splashes in its next tick`() {
        val session = world(floor = null)
        val particles = session.particles()
        session[4, 64, 3] = session.state("water")
        val cow = session.entity("cow", Vec3d(3.45, 64.0, 3.5))
        session.push("stone", Directions.EAST)
        assertEquals(cow.physics.position.x, 3.96, 1.0E-6)
        assertTrue(particles.of("splash").isEmpty())
        cow.forceTick()
        assertEquals(particles.of("splash").size, Entity.splashCount(cow.dimensions.x))
    }

    fun `an item pushed into water by slime splashes with the slime's velocity`() {
        val session = world(floor = null)
        val particles = session.particles()
        session[4, 64, 3] = session.state("water")
        val item = session.entity("item", Vec3d(3.9, 64.2, 3.5))
        session.push("slime_block", Directions.EAST, ticks = 2)
        assertEquals(item.physics.aabb!!.min.x, 4.01, 1.0E-6)
        item.assertVelocity(1.0, 0.0, 0.0)
        assertTrue(particles.spawns.isEmpty())
        item.physics.tickFluids()
        assertEquals(Entity.splashSpeed(Vec3d(1.0, 0.0, 0.0), false), 0.0894f, 1.0E-4f)
        val bubbles = particles.of("bubble")
        val splashes = particles.of("splash")
        assertEquals(bubbles.map { it.velocity.x }, List(6) { 1.0 })
        for (bubble in bubbles) assertEquals(bubble.velocity.y, -0.1, 1.0E-7)
        assertEquals(splashes.map { it.velocity }, List(6) { Vec3d(1.0, 0.0, 0.0) })
    }

    fun `slime gives remote mobs and minecarts no velocity`() {
        for ((name, x) in listOf("cow" to 3.45, "minecart" to 3.49)) {
            val session = world(floor = null)
            val entity = session.entity(name, Vec3d(x, 64.0, 3.5))
            session.push("slime_block", Directions.EAST)
            assertTrue(entity.physics.position.x > x, name)
            entity.assertVelocity(0.0, 0.0, 0.0)
        }
    }

    fun `a stuck multiplier zeroes the velocity slime gave`() {
        val session = world(floor = null)
        session[3, 64, 3] = session.state("cobweb")
        val item = session.entity("item", Vec3d(3.5, 64.2, 3.5))
        item.forceTick()
        assertTrue(item.physics.movementMultiplier.length2() > 0.0)
        session.push("slime_block", Directions.EAST)
        assertTrue(item.physics.position.x > 3.5)
        item.assertVelocity(0.0, 0.0, 0.0)
    }

    fun `a push ends with the speed factor of the block at the feet`() {
        val session = world(floor = null)
        session[3, 64, 3] = session.state("soul_sand")
        val cow = session.entity("cow", Vec3d(3.5, 64.9, 3.45))
        cow.physics.velocity.x = 0.1
        session.push("stone", Directions.SOUTH)
        assertTrue(cow.physics.position.z > 3.45)
        cow.assertVelocity(0.04, 0.0, 0.0, 1.0E-9)
    }

    fun `the speed factor lookup below is deeper for experience orbs`() {
        for ((name, expected) in listOf("experience_orb" to 0.04, "tnt" to 0.1)) {
            val session = world(floor = null)
            session[3, 63, 3] = session.state("soul_sand")
            val entity = session.entity(name, Vec3d(3.5, 64.75, 3.45))
            entity.physics.velocity.x = 0.1
            session.push("stone", Directions.SOUTH)
            assertTrue(entity.physics.position.z > 3.45, name)
            entity.assertVelocity(expected, 0.0, 0.0, 1.0E-9)
        }
    }

    private fun PlaySession.column() {
        this[4, 64, 3] = state("bubble_column").withProperties(BlockProperties.BUBBLE_COLUMN_DRAG to false)
    }

    fun `a boat above a bubble column keeps its velocity, an item rises`() {
        val session = world(floor = null)
        session.column()
        val player = session.spawn()
        val boat = session.entity("oak_boat", Vec3d(3.6, 64.1, 3.5)) as Boat
        player.attachment.vehicle = boat
        assertTrue(boat.isSimulated)
        val checks = boat.physics().bubbleSplashChecks
        session.push("stone", Directions.EAST)
        assertTrue(boat.physics.position.x > 3.6)
        boat.assertVelocity(0.0, 0.0, 0.0)
        assertEquals(boat.physics().bubbleSplashChecks, checks + 1)

        val other = world(floor = null)
        other.column()
        val item = other.entity("item", Vec3d(3.9, 64.2, 3.5))
        other.push("stone", Directions.EAST, ticks = 2)
        item.assertVelocity(0.0, 0.1, 0.0)
    }

    fun `bubble columns move neither remote mobs nor minecarts nor stuck arrows`() {
        for (name in listOf("cow", "minecart", "arrow")) {
            val session = world(floor = null)
            session.column()
            val entity = session.entity(name, Vec3d(4.0, 64.1, 3.5))
            if (entity is AbstractArrow) {
                entity.inGround = true
                session[4, 64, 4] = session.state("stone")
                entity.physics.forceTeleport(Vec3d(4.4, 64.1, 3.95))
            }
            entity.physics.pistonMove(Vec3d(0.1, 0.0, 0.0), Directions.EAST)
            entity.assertVelocity(0.0, 0.0, 0.0)
        }
    }

    fun `arrows have no velocity limit in a bubble column`() {
        val session = world(floor = null)
        session.column()
        val arrow = session.entity("arrow", Vec3d(4.3, 64.1, 3.5))
        arrow.physics.velocity.y = 1.9
        arrow.physics.pistonMove(Vec3d(0.1, 0.0, 0.0), Directions.EAST)
        arrow.assertVelocity(0.0, 2.0, 0.0)
    }

    fun `a stuck arrow falls out before the inside effects`() {
        val session = world(floor = null)
        session.column()
        val arrow = session.entity("arrow", Vec3d(4.3, 64.1, 3.5)) as AbstractArrow
        arrow.inGround = true
        arrow.physics.velocity.put(Vec3d(1.0, 1.0, 1.0))
        arrow.physics.pistonMove(Vec3d(0.1, 0.0, 0.0), Directions.EAST)
        assertFalse(arrow.inGround)
        arrow.assertVelocity(0.1, 0.2, 0.1, 1.0E-7)
    }

    fun `only simulated entities lose the velocity of a blocked axis`() {
        for ((name, expected) in listOf("cow" to 0.3, "minecart" to 0.3, "item" to 0.0)) {
            val session = world(floor = null)
            session[4, 64, 3] = session.state("stone")
            val entity = session.entity(name, Vec3d(3.0, 64.0, 3.5))
            entity.physics.velocity.x = 0.3
            entity.physics.pistonMove(Vec3d(0.5, 0.0, 0.0), Directions.EAST)
            entity.physics.pistonMove(Vec3d(0.0, 0.0, 0.0), Directions.EAST)
            session.world.updateTime(session.world.time.age + 1)
            entity.physics.pistonMove(Vec3d(0.5, 0.0, 0.0), Directions.EAST)
            session.world.updateTime(session.world.time.age + 1)
            entity.physics.pistonMove(Vec3d(0.5, 0.0, 0.0), Directions.EAST)
            assertTrue(entity.physics.horizontalCollision, name)
            entity.assertVelocity(expected, 0.0, 0.0)
        }
    }

    fun `the block restitution of a pushed non-living entity is scaled by 0,8`() {
        val session = world(floor = null)
        session[3, 63, 3] = session.state("slime_block")
        val tnt = session.entity("tnt", Vec3d(3.5, 64.0, 3.5))
        tnt.physics.velocity.y = -1.0
        tnt.physics.pistonMove(Vec3d(0.0, -0.5, 0.0), Directions.DOWN)
        tnt.assertVelocity(0.0, 0.8f.toDouble(), 0.0)
    }

    fun `a push with nothing left of the limit still runs the inside effects`() {
        val session = world(floor = null)
        session.column()
        val item = session.entity("item", Vec3d(3.9, 64.2, 3.5))
        item.physics.pistonMove(Vec3d(0.51, 0.0, 0.0), Directions.EAST)
        item.assertVelocity(0.0, 0.1, 0.0)
        val position = item.physics.position
        item.physics.velocity.x = 0.3
        item.physics.pistonMove(Vec3d(0.51, 0.0, 0.0), Directions.EAST)
        assertEquals(item.physics.position, position)
        item.assertVelocity(0.3, 0.2, 0.0)
    }

    fun `stuck multipliers some mobs never store`() {
        for ((name, block, stored) in listOf(
            Triple("wither", "cobweb", false), Triple("wither", "powder_snow", false), Triple("spider", "cobweb", false), Triple("cave_spider", "cobweb", false),
            Triple("frostbite", "powder_snow", false), Triple("frostbite", "cobweb", true), Triple("cow", "cobweb", true), Triple("cow", "powder_snow", true),
        )) {
            val session = world(floor = null)
            session[4, 64, 3] = session.state(block)
            val mob = session.entity(name, Vec3d(4.3, 64.1, 3.5))
            mob.physics.pistonMove(Vec3d(0.1, 0.0, 0.0), Directions.EAST)
            assertEquals(mob.physics.movementMultiplier.length2() > 0.0, stored, "$name $block")
        }
    }

    fun `a remote player is pushed through a wall only before its first tick`() {
        val session = world(floor = null)
        session[4, 64, 3] = session.state("stone")
        val additional = PlayerAdditional("Dummy")
        val uuid = UUID.randomUUID()
        session.tabList.uuid[uuid] = additional
        val player = RemotePlayerEntity(session, session.registries.entityType[PlayerEntity]!!, EntityData(session), Vec3d(3.3, 64.0, 3.5), EntityRotation.EMPTY, additional)
        player.init()
        session.world.entities.add(100, uuid, player)
        session.push("stone", Directions.EAST)
        assertEquals(player.physics.position.x, 3.81, 1.0E-6)

        player.forceTick()
        assertFalse(player.noPhysics)
        player.forceTeleport(Vec3d(3.3, 64.0, 3.5))
        session.push("stone", Directions.EAST)
        assertEquals(player.physics.position.x, 3.7, 1.0E-6)
    }

    fun `a shulker bullet has no physics but the inside effects`() {
        val session = world(floor = null)
        session[4, 64, 3] = session.state("stone")
        val bullet = session.entity("shulker_bullet", Vec3d(3.5, 64.2, 3.5))
        bullet.physics.pistonMove(Vec3d(0.6, 0.0, 0.0), Directions.EAST)
        assertEquals(bullet.physics.position.x, 4.1, 1.0E-9)
        session.column()
        bullet.physics.pistonMove(Vec3d(0.1, 0.0, 0.0), Directions.EAST)
        bullet.assertVelocity(0.0, 0.1, 0.0)
    }
}
