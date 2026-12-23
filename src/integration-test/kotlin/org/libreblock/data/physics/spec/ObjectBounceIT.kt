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
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

/** Bounces of items, orbs, falling blocks, TNT, fishing bobbers, rockets and boats. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class ObjectBounceIT {
    private fun state(name: String) = CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default

    private fun PlaySession.entity(name: String, y: Double = 64.0): Entity {
        registries.parent = CreativeTestUtil.vanilla
        val entity = registries.entityType[minecraft(name)]!!.build(this, Vec3d(0.5, y, 0.5), EntityRotation.EMPTY, EntityData(this), UUID.randomUUID())!!
        entity.init()
        world.entities.add(100, null, entity)
        return entity
    }

    /** The height of the top of [block], which is at (0, 63, 0). */
    private fun top(block: String) = when (block) {
        "red_bed" -> 63.5625
        "straw_bed" -> 63.25
        "shelf_mushroom" -> 63.6875
        "honey_block" -> 63.9375
        else -> 64.0
    }

    private fun on(block: String, name: String, above: Double = 0.0): Entity {
        val session = world(null)
        for (x in -2..2) for (z in -2..2) session[x, 63, z] = state(block)
        return session.entity(name, top(block) + above)
    }

    private fun Entity.moved(velocity: Double): Double {
        physics.velocity.put(Vec3d(0.0, velocity, 0.0))
        physics.move()
        return physics.velocity.y
    }

    /** The velocity after a whole tick whose gravity brings it to −0.5. */
    private fun Entity.ticked(gravity: Double): Double {
        physics.velocity.put(Vec3d(0.0, -0.5 + gravity, 0.0))
        physics.tick()
        return physics.velocity.y
    }

    fun `block restitution of a landing item`() {
        for ((block, speed) in listOf("slime_block" to 0.4, "red_bed" to 0.3, "straw_bed" to 0.0, "stone" to 0.0, "honey_block" to 0.0)) assertEquals(on(block, "item").moved(-0.5), speed, 1.0E-7, block)
        assertEquals(on("slime_block", "item").ticked(0.04), 0.392, 1.0E-7)
        assertEquals(on("red_bed", "item").ticked(0.04), 0.294, 1.0E-7)
        assertEquals(on("slime_block", "falling_block").moved(-0.5), 0.4, 1.0E-7)
    }

    fun `a landing after half the move`() {
        val item = on("slime_block", "item", 0.25)
        assertEquals(item.moved(-0.5), 0.41184, 1.0E-7)
        assertEquals(item.physics.position.y, 64.0)
        assertTrue(item.physics.onGround)
    }

    fun `no bounce at the gravity, while sneaking or on a suppressing block`() {
        assertEquals(on("slime_block", "item").moved(-0.04), 0.0)
        assertEquals(on("slime_block", "item").apply { data[Entity.FLAGS_DATA] = 0x02 }.moved(-0.5), 0.0)
        val session = world(null)
        session[0, 63, 0] = state("slime_block")
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("suppresses_bounce") to Tag(setOf(state("slime_block").block))))))
        assertEquals(session.entity("item").moved(-0.5), 0.0)
    }

    fun `ceilings and walls stop the axis`() {
        val session = world(null)
        session[0, 66, 0] = state("slime_block")
        session[1, 65, 0] = state("slime_block")
        val item = session.entity("item", 65.7)
        assertEquals(item.moved(0.5), 0.0)
        item.physics.forceTeleport(Vec3d(0.8, 65.2, 0.5))
        item.physics.velocity.put(Vec3d(0.5, 0.0, 0.0))
        item.physics.move()
        assertEquals(item.physics.velocity.x, 0.0)
    }

    fun `an orb overwrites every bounce`() {
        for (block in listOf("stone", "slime_block", "honey_block")) {
            val orb = on(block, "experience_orb")
            orb.physics.tick()
            assertEquals(orb.ticked(0.03), 0.2, 1.0E-7, block)
        }
    }

    fun `tnt turns its bounce around`() {
        assertEquals(on("slime_block", "tnt").moved(-0.5), 0.4, 1.0E-7)
        assertEquals(on("slime_block", "tnt").ticked(0.04), -0.196, 1.0E-7)
    }

    fun `a boat has no drag in the formula`() {
        assertEquals(on("slime_block", "oak_boat").moved(-0.5), 0.4, 1.0E-7)
        assertEquals(on("slime_block", "oak_boat", 0.25).moved(-0.5), (0.5 * 0.04 + 0.5) * 0.8, 1.0E-7)
    }

    fun `only a bobbing fishing bobber bounces`() {
        val bobber = on("slime_block", "fishing_bobber") as FishingBobber
        assertEquals(bobber.moved(-0.5), 0.4, 1.0E-7)
        assertEquals(bobber.physics.getGravity(0.0), 0.03f.toDouble())
        bobber.data[Entity.NO_GRAVITY_DATA] = true
        assertEquals(bobber.physics.getGravity(0.0), 0.0)
    }

    fun `a rocket keeps its velocity`() {
        val rocket = on("slime_block", "firework_rocket")
        assertEquals(rocket.physics.getGravity(0.0), 0.0)
        rocket.physics.velocity.put(Vec3d(0.0, -0.54, 0.0))
        rocket.tick()
        assertEquals(rocket.physics.velocity.y, -0.5, 1.0E-9)
    }
}
