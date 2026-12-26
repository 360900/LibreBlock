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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.FixedCollision
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.shapes.collision.context.ParticleCollisionContext
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.ParticleTestUtil
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.input.interaction.InteractionSpecUtil.state
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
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

    private fun assertCandidates(particle: TestParticle, movement: Vec3d, candidates: Int) {
        val box = particle.aabb
        val world = particle.session.world
        val shape = CollisionShape(world, ParticleCollisionContext(particle, box), box, movement, null)
        try {
            var fullCount = 0
            shape.forEachAABB { fullCount++ }
            assertEquals(fullCount, candidates, "full query")
            val near = NearShapes()
            assertEquals(CollisionShape.isFree(world, box, movement.x, movement.y, movement.z, near), candidates == 0)
            assertTrue(near.complete)
            assertEquals(near.count, candidates)
            assertEquals(near.calculateMaxDistance(box, Vec3d.EMPTY, movement.y, Axes.Y), shape.calculateMaxDistance(box, Vec3d.EMPTY, movement.y, Axes.Y))
        } finally {
            shape.free()
        }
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

    /** Where nothing is said to be in the way, the real query does not shorten the movement either. */
    fun `free space has no shape`() {
        val session = session("stone", "oak_fence", "oak_slab", "short_grass", "snow", "ladder", "oak_stairs", "scaffolding", "bamboo")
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
            val shape = CollisionShape(session.world, ParticleCollisionContext(particle, box), box, movement, null)
            val offset = MVec3d()
            for (axis in listOf(Axes.Y, Axes.X, Axes.Z)) {
                val distance = movement[axis]
                assertEquals(shape.calculateMaxDistance(box, offset.unsafe, distance, axis), distance, 0.0, "$box $movement")
                offset[axis] = distance
            }
            shape.free()
        }
        assertTrue(free > 1000, "$free")
    }

    /** The shapes the quick query collects stop a box exactly where the real query does. */
    fun `near shapes stop like the real query`() {
        val session = session("stone", "oak_fence", "oak_slab", "snow", "ladder", "oak_stairs", "scaffolding", "bamboo", "cobblestone_wall", "hopper", "lectern")
        val random = Random(5)
        val particle = TestParticle(session, 65.0)
        val near = NearShapes()
        var stopped = 0
        repeat(40_000) {
            fun next(range: Double) = (random.nextDouble() - 0.5) * range
            val x = next(14.0); val y = 65.0 + next(12.0); val z = next(14.0)
            val size = 0.05 + random.nextDouble() * 0.4
            val box = AABB(x, y, z, x + size, y + size, z + size)
            val movement = Vec3d(next(1.0), next(1.0), next(1.0))
            CollisionShape.isFree(session.world, box, movement.x, movement.y, movement.z, near)
            if (!near.complete) return@repeat
            val shape = CollisionShape(session.world, ParticleCollisionContext(particle, box), box, movement, null)
            val offset = MVec3d()
            for (axis in listOf(Axes.Y, Axes.X, Axes.Z)) {
                val distance = shape.calculateMaxDistance(box, offset.unsafe, movement[axis], axis)
                assertEquals(near.calculateMaxDistance(box, offset.unsafe, movement[axis], axis), distance, 0.0, "$box $movement")
                if (distance != movement[axis]) stopped++
                offset[axis] = distance
            }
            shape.free()
        }
        assertTrue(stopped > 1000, "$stopped")
    }

    /** Beside a fence, not at it: one shape for each such particle and tick took 5 microseconds. */
    fun `a particle beside a fence asks for no collision shape`() {
        val session = createSession(1)
        session.world.fill(4, 60, 4, 4, 70, 4, session.registries.block[minecraft("oak_fence")]!!.states.default)
        val beside = AABB(4.75, 65.0, 4.75, 4.95, 65.2, 4.95)
        assertTrue(CollisionShape.isFree(session.world, beside, 0.0, -0.05, 0.0))
        assertFalse(CollisionShape.isFree(session.world, beside, -0.2, 0.0, -0.2))
        assertFalse(CollisionShape.isFree(session.world, AABB(4.4, 71.51, 4.4, 4.6, 71.7, 4.6), 0.0, -0.05, 0.0))
        assertTrue(CollisionShape.isFree(session.world, AABB(4.4, 71.51, 4.4, 4.6, 71.7, 4.6), 0.0, 0.05, 0.0))
    }

    /** The shape kept with a state is the one its rule gives there and for that entity. */
    fun `kept shapes equal those of the rules`() {
        val session = createSession(1)
        val context = ParticleCollisionContext(TestParticle(session, 65.0))
        val position = BlockPosition(3, 64, -7)
        var kept = 0
        for (block in session.registries.block) {
            val rule = BlockShapes[block.identifier] ?: continue
            for (state in block.states) {
                val fixed = state.fixedCollision
                if (fixed === FixedCollision.NONE) continue
                kept++
                assertEquals(fixed.shape, rule.collision(state.shapeProperties(), position, ShapeContext.of(context)), "$state")
                assertSame(state.fixedCollision, fixed)
            }
        }
        assertTrue(kept > 1000, "$kept")
        for (name in listOf("scaffolding", "powder_snow", "shulker_box", "moving_piston", "bamboo", "water")) {
            assertSame(session.registries.block[minecraft(name)]!!.states.default.fixedCollision, FixedCollision.NONE, name)
        }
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

    fun `the dimension limits do not make the bottom and top rows outer faces`() {
        val session = createSession(1, dimension = DimensionProperties(minY = 64, height = 16))
        for (y in listOf(64, 79)) {
            session.world[BlockPosition(4, y, 4)] = state(session, "oak_slab").with("type", "bottom")
            val particle = TestParticle(session, y + 0.75)
            assertCandidates(particle, Vec3d(0.0, -0.5, 0.0), 1)
            particle.move(0.0, -0.5, 0.0)
            assertEquals(particle.y, y + 0.5)
        }
    }

    fun `a bottom slab on a clamped query face is left out`() {
        for ((bottom, y) in listOf(BlockPosition.MIN_Y to BlockPosition.MIN_Y + 1, BlockPosition.MAX_Y - 15 to BlockPosition.MAX_Y - 1)) {
            val session = createSession(1, dimension = DimensionProperties(minY = bottom, height = 16))
            session.world[BlockPosition(4, y, 4)] = state(session, "oak_slab").with("type", "bottom")
            val particle = TestParticle(session, y + 0.75)
            assertCandidates(particle, Vec3d(0.0, -0.5, 0.0), 0)
            particle.move(0.0, -0.5, 0.0)
            assertEquals(particle.y, y + 0.25)
        }
    }

    fun `an ordinary slab outside the swept box supplies no candidate`() {
        val session = createSession(1)
        val slab = state(session, "oak_slab").with("type", "bottom")!!
        for (position in listOf(BlockPosition(3, 64, 4), BlockPosition(4, 64, 5), BlockPosition(4, 63, 4))) {
            session.world[position] = slab
        }
        assertCandidates(TestParticle(session, 64.5), Vec3d(0.0, -0.25, 0.0), 0)
    }

    fun `a particle moves on the larger horizontal axis first`() {
        val session = createSession(1)
        session.world[BlockPosition(5, 64, 5)] = state(session, "oak_slab").with("type", "bottom")
        val xFirst = TestParticle(session, 64.125).apply { setSize(0.25f, 0.25f) }
        xFirst.move(0.75, 0.0, 0.625)
        assertEquals(xFirst.position, Vec3d(5.25, 64.125, 4.875))
        val zFirst = TestParticle(session, 64.125).apply { setSize(0.25f, 0.25f) }
        zFirst.move(0.625, 0.0, 0.75)
        assertEquals(zFirst.position, Vec3d(4.875, 64.125, 5.25))
    }

    fun `a second move sees the changed block and leaves its old shape behind`() {
        val session = createSession(1)
        val position = BlockPosition(5, 64, 4)
        session.world[position] = state(session, "oak_slab").with("type", "bottom")
        val particle = TestParticle(session, 64.125).apply { setSize(0.25f, 0.25f) }
        particle.move(0.75, 0.0, 0.0)
        assertEquals(particle.x, 4.875)
        session.world[position] = state(session, "oak_fence_gate").with("open", true)
        assertCandidates(particle, Vec3d(0.75, 0.0, 0.0), 0)
        particle.move(0.75, 0.0, 0.0)
        assertEquals(particle.x, 5.625)
        assertEquals(particle.shapes, 1)
    }

    fun `a missing chunk supplies no candidate`() {
        val session = createSession()
        val particle = TestParticle(session, 64.0)
        assertCandidates(particle, Vec3d(0.0, -0.05, 0.0), 0)
        particle.fall()
        assertEquals(particle.shapes, 0)
    }
}
