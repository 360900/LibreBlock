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

package org.libreblock.gui.rendering.particle

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantLock
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.particle.types.SuspendedParticle
import org.libreblock.gui.rendering.particle.types.TrackingEmitter
import java.util.*

/** The particle engine of spec `rendering/particles`: the render groups, the admission queue, the tracking emitters and the engine tick. */
class ParticleEngine(val random: Random) {
    val lock = ReentrantLock()
    val groups = EnumMap<ParticleGroups, ArrayList<Particle>>(ParticleGroups::class.java).apply { for (group in ParticleGroups.entries) this[group] = ArrayList() }
    val queue = ArrayDeque<Particle>()
    val emitters = ArrayList<TrackingEmitter>()
    var spores = 0
        private set

    /** The item-pickup group as of its last change; entity rendering reads it without waiting for [lock], which the particle mesh holds for a whole frame */
    @Volatile
    var pickups: List<Particle> = emptyList()
        private set

    val size get() = groups.values.sumOf { it.size }

    operator fun get(group: ParticleGroups): List<Particle> = groups[group]!!

    fun add(particle: Particle) = lock.locked {
        if (particle is TrackingEmitter) {
            emitters += particle
            return@locked
        }
        if (particle is SuspendedParticle && particle.limited) {
            if (spores >= SPORE_LIMIT) return@locked
            spores++
            particle.counted = true
        }
        queue += particle
    }

    fun release(particle: Particle) = lock.locked {
        if (particle is SuspendedParticle && particle.limited) spores--
    }

    /** Admits one queued particle to its render group under the 16384/12288/4096 rule. */
    fun admit(group: MutableList<Particle>): Boolean {
        val size = group.size
        if (size >= MAX_GROUP_SIZE) return false
        if (size < RESERVOIR_START) return true
        val probability = (MAX_GROUP_SIZE - size) / RESERVOIR_SIZE
        return random.nextFloat() < probability * probability
    }

    /** [limit]: the most particles of all groups together; those above it are dropped. */
    fun tick(limit: Int = Int.MAX_VALUE) = lock.locked {
        tick(emitters)
        for (group in groups.values) tick(group)
        while (queue.isNotEmpty()) {
            val particle = queue.removeFirst()
            val group = groups[particle.group]!!
            if (size < limit && admit(group)) group += particle else particle.remove()
        }
        pickups = groups[ParticleGroups.ITEM_PICKUP]!!.toList()
    }

    private fun tick(particles: MutableList<out Particle>) {
        val iterator = particles.iterator()
        while (iterator.hasNext()) {
            val particle = iterator.next()
            if (!particle.removed) particle.tick()
            if (particle.removed) iterator.remove()
        }
    }

    fun clear() = lock.locked {
        for (group in groups.values) {
            for (particle in group) particle.remove()
            group.clear()
        }
        for (particle in queue) particle.remove()
        queue.clear()
        emitters.clear()
        pickups = emptyList()
    }

    private inline fun <T> Lock.locked(block: () -> T): T {
        lock()
        try {
            return block()
        } finally {
            unlock()
        }
    }

    companion object {
        const val MAX_GROUP_SIZE = 16384
        const val RESERVOIR_START = 12288
        const val RESERVOIR_SIZE = 4096.0f
        const val SPORE_LIMIT = 1000
    }
}
