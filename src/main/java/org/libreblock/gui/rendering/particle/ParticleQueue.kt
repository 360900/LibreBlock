/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package org.libreblock.gui.rendering.particle

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.gui.rendering.particle.types.Particle

class ParticleQueue(val renderer: ParticleRenderer) {
    private val lock = Lock.lock()
    private val queue: ArrayDeque<Particle> = ArrayDeque()

    operator fun plusAssign(particle: Particle) = queue(particle)
    fun queue(particle: Particle) {
        lock.locked { queue += particle }
    }

    fun clear() = lock.locked {
        queue.clear()
    }

    fun addTo(list: MutableList<Particle>) {
        if (queue.isEmpty()) return
        lock.lock()

        while (queue.isNotEmpty()) {
            val size = list.size
            if (size >= renderer.maxAmount) break
            val particle = queue.removeFirst()
            if (!admit(size)) continue
            list.add(particle)
        }

        lock.unlock()
    }

    private fun admit(size: Int): Boolean {
        if (size >= MAX_GROUP_SIZE) return false
        if (size < RESERVOIR_START) return true
        val probability = (MAX_GROUP_SIZE - size).toFloat() / RESERVOIR_SIZE
        return renderer.random.nextFloat() < probability * probability
    }

    companion object {
        const val MAX_GROUP_SIZE = 16384
        const val RESERVOIR_START = 12288
        const val RESERVOIR_SIZE = 4096.0f
    }
}
