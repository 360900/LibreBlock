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

package org.libreblock.data.world.particle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.world.particle.ExplosionParticles.BlockParticle
import org.libreblock.data.world.particle.ExplosionParticles.Explosion
import org.libreblock.protocol.packets.s2c.play.sound.PlayedSound
import org.libreblock.protocol.packets.s2c.play.world.ExplosionS2CP
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Test vectors of spec other/gaps-8 Part 3. */
class ExplosionParticlesTest {
    private val poof = ParticleData(ParticleType(minecraft("poof")))
    private val other = ParticleData(ParticleType(minecraft("smoke")))

    /** Draws in consumption order: integers from [ints], floats from [floats], each repeating its last value. */
    private class Draws(private val ints: MutableList<Int>, private val floats: MutableList<Float>) : Random() {
        val bounds = ArrayList<Int>()
        var floatDraws = 0
        override fun nextInt(bound: Int): Int {
            bounds += bound
            return if (ints.size > 1) ints.removeAt(0) else ints[0]
        }

        override fun nextFloat(): Float {
            floatDraws++
            return if (floats.size > 1) floats.removeAt(0) else floats[0]
        }
    }

    private class Spawn(val particle: ParticleData, val position: Vec3d, val velocity: Vec3d)

    private fun tick(tracker: ExplosionParticles, random: Random, all: Boolean = true, air: Boolean = true): List<Spawn> {
        val spawned = ArrayList<Spawn>()
        tracker.tick(all, random, { air }) { particle, position, velocity -> spawned += Spawn(particle, position, velocity) }
        return spawned
    }

    @Test
    fun `sound pitch then seed`() {
        val random = Draws(mutableListOf(0), mutableListOf(0.75f, 0.25f))
        var played: Pair<Float, Long>? = null
        ExplosionS2CP.sound(PlayedSound(minecraft("entity.generic.explode")), random) { _, pitch, seed -> played = Pair(pitch, seed) }
        assertEquals(0.77f, played!!.first, 1.0E-6f)
        assertEquals(2, random.floatDraws)
        assertEquals(4.0f, ExplosionS2CP.VOLUME)
    }

    @Test
    fun `no sound no draws`() {
        val random = Draws(mutableListOf(0), mutableListOf(0.5f))
        ExplosionS2CP.sound(null, random) { _, _, _ -> throw AssertionError() }
        assertEquals(0, random.floatDraws)
    }

    @Test
    fun `first sample`() {
        val tracker = ExplosionParticles()
        tracker.add(Explosion(Vec3d(0.5, 64.5, 0.5), 4.0f, 10, listOf(BlockParticle(poof, 1.0f, 1.0f, 1))))
        val random = Draws(mutableListOf(0, 0), mutableListOf(0.75f, 0.5f, 0.5f, 0.125f, 0.5f, 0.5f))
        val spawned = tick(tracker, random)
        assertEquals(10, spawned.size)
        val first = spawned.first()
        assertEquals(Vec3d(2.5, 64.5, 0.5), first.position)
        assertEquals(0.508333, first.velocity.x, 1.0E-5)
        assertEquals(0.0, first.velocity.y)
        assertEquals(0.0, first.velocity.z)
        assertEquals(listOf(10, 1), random.bounds.take(2))
        assertEquals(0, tracker.size)
    }

    @Test
    fun `several explosions share one budget weighted by block count`() {
        val tracker = ExplosionParticles()
        tracker.add(Explosion(Vec3d(0.0, 0.0, 0.0), 4.0f, 300, listOf(BlockParticle(poof, 1.0f, 1.0f, 1))))
        tracker.add(Explosion(Vec3d(100.0, 0.0, 0.0), 4.0f, 400, listOf(BlockParticle(poof, 1.0f, 1.0f, 1))))
        val first = tick(tracker, Draws(mutableListOf(299, 0), mutableListOf(0.5f)))
        assertEquals(512, first.size)
        assertTrue(first.first().position.x < 50.0)

        tracker.add(Explosion(Vec3d(0.0, 0.0, 0.0), 4.0f, 300, listOf(BlockParticle(poof, 1.0f, 1.0f, 1))))
        tracker.add(Explosion(Vec3d(100.0, 0.0, 0.0), 4.0f, 400, listOf(BlockParticle(poof, 1.0f, 1.0f, 1))))
        val random = Draws(mutableListOf(300, 0), mutableListOf(0.5f))
        val second = tick(tracker, random)
        assertTrue(second.first().position.x > 50.0)
        assertEquals(700, random.bounds.first())
    }

    @Test
    fun `decreased particles clear the list without sampling`() {
        val tracker = ExplosionParticles()
        tracker.add(Explosion(Vec3d.EMPTY, 4.0f, 300, listOf(BlockParticle(poof, 1.0f, 1.0f, 1))))
        val random = Draws(mutableListOf(0), mutableListOf(0.5f))
        assertEquals(0, tick(tracker, random, all = false).size)
        assertEquals(0, tracker.size)
        assertEquals(0, random.bounds.size + random.floatDraws)
    }

    @Test
    fun `entry draw walks the weights`() {
        for ((draw, expected) in listOf(2 to poof, 3 to other)) {
            val tracker = ExplosionParticles()
            tracker.add(Explosion(Vec3d.EMPTY, 4.0f, 1, listOf(BlockParticle(poof, 1.0f, 1.0f, 3), BlockParticle(other, 1.0f, 1.0f, 1))))
            val spawned = tick(tracker, Draws(mutableListOf(0, draw), mutableListOf(0.5f)))
            assertEquals(expected, spawned.single().particle)
        }
    }

    @Test
    fun `a sample inside a block stops after the distance draw`() {
        val tracker = ExplosionParticles()
        tracker.add(Explosion(Vec3d.EMPTY, 4.0f, 2, listOf(BlockParticle(poof, 1.0f, 1.0f, 1))))
        val random = Draws(mutableListOf(0), mutableListOf(0.5f))
        assertEquals(0, tick(tracker, random, air = false).size)
        assertEquals(listOf(2, 2), random.bounds)
        assertEquals(8, random.floatDraws)
    }

    @Test
    fun `only zero weights are not tracked`() {
        val tracker = ExplosionParticles()
        tracker.add(Explosion(Vec3d.EMPTY, 4.0f, 10, listOf(BlockParticle(poof, 1.0f, 1.0f, 0))))
        tracker.add(Explosion(Vec3d.EMPTY, 4.0f, 10, emptyList()))
        assertEquals(0, tracker.size)
    }
}
