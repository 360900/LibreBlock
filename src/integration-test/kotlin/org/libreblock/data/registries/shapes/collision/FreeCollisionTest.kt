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

package org.libreblock.data.registries.shapes.collision

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.blocks.shapes.collision.context.ParticleCollisionContext
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.gui.rendering.particle.ParticleTestUtil
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

@Test(groups = ["physics", "particle"])
class FreeCollisionTest {
    private class TestParticle(session: PlaySession, y: Double) : BillboardParticle(session, 4.5, y, 4.5, Vec3d.EMPTY, ParticleTestUtil.Scripted()) {
        var shapes = 0

        fun fall() = move(0.0, -0.05, 0.0)

        override fun collide(x: Double, y: Double, z: Double) = super.collide(x, y, z).also { shapes++ }
    }

    private fun session(vararg blocks: String): PlaySession {
        val session = createSession(1)
        val random = Random(7)
        val states = blocks.map { session.registries.block[minecraft(it)]!!.states.default }
        for (x in -8..8) for (y in 60..70) for (z in -8..8) {
            if (random.nextInt(12) == 0) session.world.fill(x, y, z, x, y, z, states[random.nextInt(states.size)])
        }
        return session
    }

    /** Where nothing is said to be near, the real query finds nothing either. */
    fun `free space has no shape`() {
        val session = session("stone", "oak_fence", "oak_slab", "short_grass", "snow", "ladder")
        val random = Random(3)
        val particle = TestParticle(session, 65.0)
        var free = 0
        repeat(20_000) {
            fun next(range: Double) = (random.nextDouble() - 0.5) * range
            val x = next(14.0); val y = 65.0 + next(12.0); val z = next(14.0)
            val size = 0.05 + random.nextDouble() * 0.4
            val box = AABB(x, y, z, x + size, y + size, z + size)
            val movement = Vec3d(next(1.0), next(1.0), next(1.0))
            if (!CollisionShape.isFree(session.world, box, movement.x, movement.y, movement.z)) return@repeat
            free++
            assertEquals(CollisionShape(session.world, ParticleCollisionContext(particle, box), box, movement, null).count, 0, "$box $movement")
        }
        assertTrue(free > 1000, "$free")
    }

    fun `blocks near a box are not free`() {
        val session = createSession(1)
        session.world.fill(4, 64, 4, 4, 64, 4, session.registries.block[minecraft("stone")]!!.states.default)
        val above = AABB(4.4, 65.02, 4.4, 4.6, 65.2, 4.6)
        assertFalse(CollisionShape.isFree(session.world, above, 0.0, -0.05, 0.0))
        assertTrue(CollisionShape.isFree(session.world, above, 0.0, 0.05, 0.0))
        assertTrue(CollisionShape.isFree(session.world, AABB(4.4, 70.0, 4.4, 4.6, 70.2, 4.6), 0.0, -0.05, 0.0))
    }

    fun `a particle in the air asks for no collision shape`() {
        val session = createSession(1)
        session.world.fill(4, 64, 4, 4, 64, 4, session.registries.block[minecraft("stone")]!!.states.default)
        val particle = TestParticle(session, 200.0)
        repeat(1000) { particle.fall() }
        assertEquals(particle.shapes, 0)
        assertEquals(particle.y, 150.0, 0.001)
        val low = TestParticle(session, 65.05)
        low.fall()
        assertEquals(low.shapes, 1)
    }

    fun `a particle still lands on a block`() {
        val session = createSession(1)
        session.world.fill(4, 64, 4, 4, 64, 4, session.registries.block[minecraft("stone")]!!.states.default)
        val particle = TestParticle(session, 66.0)
        repeat(100) { particle.fall() }
        assertEquals(particle.y, 65.0, 0.001)
        assertTrue(particle.onGround)
    }
}
