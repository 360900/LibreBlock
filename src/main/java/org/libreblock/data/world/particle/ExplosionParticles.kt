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
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import java.util.*
import kotlin.math.cbrt
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/** The level's client explosion particle tracker (spec other/gaps-8 statements 16.3, 18 and 19). */
class ExplosionParticles {
    class BlockParticle(val particle: ParticleData, val scaling: Float, val speed: Float, val weight: Int)
    class Explosion(val center: Vec3d, val radius: Float, val blockCount: Int, val particles: List<BlockParticle>) {
        val totalWeight = particles.sumOf { it.weight }
    }

    fun interface Spawner {
        fun spawn(particle: ParticleData, position: Vec3d, velocity: Vec3d)
    }

    private val pending = ArrayList<Explosion>()
    val size get() = synchronized(pending) { pending.size }

    /** Statement 16.3: tracked only when the block particle list has a total weight above 0. */
    fun add(explosion: Explosion) {
        if (explosion.totalWeight <= 0) return
        synchronized(pending) { pending += explosion }
    }

    /** Statement 18, once per client level tick; the particle option is read now. */
    fun tick(all: Boolean, random: Random, air: (BlockPosition) -> Boolean, spawn: Spawner) {
        val explosions = synchronized(pending) { pending.toList().also { pending.clear() } }
        if (!all) return
        var total = 0L
        for (explosion in explosions) total += explosion.blockCount
        check(total <= Int.MAX_VALUE) { "Explosion block counts above ${Int.MAX_VALUE}: $total" }
        val samples = min(total.toInt(), MAX_SAMPLES)
        for (i in 0 until samples) sample(explosions, total.toInt(), random, air, spawn)
    }

    /** Statement 19. */
    private fun sample(explosions: List<Explosion>, total: Int, random: Random, air: (BlockPosition) -> Boolean, spawn: Spawner) {
        var r = random.nextInt(total)
        val explosion = explosions.first { r -= it.blockCount; r < 0 }
        val x = 2.0 * random.nextFloat() - 1.0
        val y = 2.0 * random.nextFloat() - 1.0
        val z = 2.0 * random.nextFloat() - 1.0
        val length = sqrt(x * x + y * y + z * z)
        val direction = if (length < ZERO_LENGTH) Vec3d.EMPTY else Vec3d(x / length, y / length, z / length)
        val distance = cbrt(random.nextFloat().toDouble()).toFloat() * explosion.radius
        val offset = Vec3d(direction.x * distance, direction.y * distance, direction.z * distance)
        val center = explosion.center
        if (!air(BlockPosition(floor(center.x + offset.x).toInt().clampX(), floor(center.y + offset.y).toInt().clampY(), floor(center.z + offset.z).toInt().clampZ()))) return
        val speed = 0.5f / (distance / explosion.radius + 0.1f) * random.nextFloat() * random.nextFloat() + 0.3f
        var w = random.nextInt(explosion.totalWeight)
        val entry = explosion.particles.first { w -= it.weight; w < 0 }
        val scaling = entry.scaling.toDouble()
        val velocity = (speed * entry.speed).toDouble()
        spawn.spawn(entry.particle, Vec3d(center.x + offset.x * scaling, center.y + offset.y * scaling, center.z + offset.z * scaling), Vec3d(direction.x * velocity, direction.y * velocity, direction.z * velocity))
    }

    companion object {
        const val MAX_SAMPLES = 512
        const val ZERO_LENGTH = 1.0E-5f

        /** Statement 16.1: the explosion sound pitch from two single-precision draws. */
        fun pitch(u1: Float, u2: Float) = (1.0f + (u1 - u2) * 0.2f) * 0.7f
    }
}
