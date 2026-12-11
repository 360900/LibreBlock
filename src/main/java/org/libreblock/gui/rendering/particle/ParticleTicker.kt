/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.world.chunk.ChunkUtil.isInViewDistance
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.particle.mesh.ParticleMeshBuilder
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.protocol.network.session.play.PlaySessionStates
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class ParticleTicker(val renderer: ParticleRenderer) {
    private val particles = renderer.particles
    private val context = renderer.context


    private fun canTick(): Boolean {
        if (context.requireSession().state != PlaySessionStates.PLAYING) return false
        if (!renderer.enabled) return false
        if (!context.state.running) return false


        return true
    }

    private fun Particle.tick(viewDistance: Int, cameraPosition: ChunkPosition, millis: ValueTimeMark) {
        if (!chunkPosition.isInViewDistance(viewDistance, cameraPosition)) { // ToDo: Check fog distance
            dead = true
        }
        if (dead) return
        ignoreAll { tryTick(millis) }
    }

    fun tick(mesh: ParticleMeshBuilder?, translucent: ParticleMeshBuilder?) {
        if (!canTick()) return

        val camera = context.requireSession().camera.entity.physics.positionInfo
        val cameraPosition = camera.chunkPosition
        val viewDistance = context.requireSession().world.view.particleViewDistance
        val start = now()
        var time = start
        val running = context.requireSession().world.runsNormally


        particles.lock.lock()
        if (running) renderer.queue.addTo(particles.particles)

        val iterator = particles.particles.iterator()
        var index = 0
        for (particle in iterator) {
            if (running) particle.tick(viewDistance, cameraPosition, time)

            if (particle.dead) {
                iterator.remove()
                continue
            }
            if (mesh != null && translucent != null) {
                particle.addVertex(mesh, translucent, time)
            }
            if (index % 1000 == 0) { // don't spam the os with time calls
                time = now()
                if (time - start > MAX_TICK_TIME) {
                    break
                }
            }
            index++
        }
        if (running) renderer.queue.addTo(particles.particles)
        particles.lock.unlock()
    }

    fun init() {
        context.requireSession().ticker += { tick(null, null) }
    }

    companion object {
        val MAX_TICK_TIME = 5.milliseconds
    }
}
