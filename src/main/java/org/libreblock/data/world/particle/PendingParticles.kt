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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/**
 * Takes the particles of a session whose particle renderer is not attached yet; [attach] hands them to the renderer, which then also gets every later one, so none is dropped.
 * Spawns are held as requests: a particle is only created once the renderer and the models its sprites come from are there.
 */
class PendingParticles(private val limit: Int = LIMIT) : AbstractParticleRenderer {
    override val random: Random = ParticleRandom()
    private val held = ArrayDeque<(AbstractParticleRenderer) -> Unit>()
    private var target: AbstractParticleRenderer? = null

    val size get() = synchronized(held) { held.size }

    /** Runs [action] on the renderer, or holds it until there is one; true when it was held */
    private fun hold(action: (AbstractParticleRenderer) -> Unit): Boolean {
        synchronized(held) {
            if (target != null) return false
            if (held.size >= limit) held.removeFirst()
            held.addLast(action)
            return true
        }
    }

    override fun add(particle: Particle) {
        if (!hold { it.add(particle) }) target!!.add(particle)
    }

    override fun spawn(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d, data: ParticleData, configure: ((Particle) -> Unit)?): Particle? {
        val copy = MVec3d(velocity.x, velocity.y, velocity.z)
        if (hold { it.spawn(session, type, position, copy, data, configure) }) return null
        return target!!.spawn(session, type, position, velocity, data, configure)
    }

    override fun release(particle: Particle) {
        synchronized(held) { if (target == null) return }
        target!!.release(particle)
    }

    override fun removeAll() {
        synchronized(held) {
            if (target == null) return held.clear()
        }
        target!!.removeAll()
    }

    fun attach(renderer: AbstractParticleRenderer) {
        val actions = synchronized(held) {
            target = renderer
            held.toList().also { held.clear() }
        }
        for (action in actions) action(renderer)
    }

    companion object {
        const val LIMIT = 4096
    }
}
