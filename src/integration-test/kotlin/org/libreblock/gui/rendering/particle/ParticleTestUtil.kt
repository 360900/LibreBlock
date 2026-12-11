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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.registries.VanillaRegistries
import org.libreblock.data.world.World
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.protocol.versions.Versions
import java.util.*

object ParticleTestUtil {

    /** A source whose draws are taken in order from [values]; an exhausted or mismatching script falls back to 0 or false. */
    open class Scripted(vararg values: Any) : Random() {
        val values = ArrayDeque(values.toList())
        var draws = 0
        private fun take(): Any? {
            draws++
            return values.pollFirst()
        }

        override fun nextInt(bound: Int) = (take() as? Number)?.toInt() ?: 0
        override fun nextInt() = (take() as? Number)?.toInt() ?: 0
        override fun nextFloat() = (take() as? Number)?.toFloat() ?: 0.0f
        override fun nextDouble() = (take() as? Number)?.toDouble() ?: 0.0
        override fun nextGaussian() = (take() as? Number)?.toDouble() ?: 0.0
        override fun nextBoolean() = take() as? Boolean ?: false
        override fun nextLong() = (take() as? Number)?.toLong() ?: 0L
    }

    /** A source that returns [float] for every uniform and [int] for every bounded draw. */
    class Constant(val float: Double, val int: Int = 0, val boolean: Boolean = false) : Random() {
        override fun nextInt(bound: Int) = int
        override fun nextFloat() = float.toFloat()
        override fun nextDouble() = float
        override fun nextGaussian() = float
        override fun nextBoolean() = boolean
    }

    data class Request(val type: String, val position: Vec3d, val velocity: Vec3d, val data: ParticleData, val particle: Particle?)

    /** A particle renderer that records every creation request and keeps the created particles in an engine. */
    open class Recorder(override val random: Random = Scripted()) : AbstractParticleRenderer {
        val requests = mutableListOf<Request>()
        val engine = ParticleEngine(random)
        val added = mutableListOf<Particle>()

        override fun add(particle: Particle) {
            added += particle
            engine.add(particle)
        }

        override fun release(particle: Particle) = engine.release(particle)

        override fun spawn(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d, data: ParticleData, configure: ((Particle) -> Unit)?): Particle? {
            val particle = super.spawn(session, type, position, velocity, data, configure)
            requests += Request(type.identifier.path, position, Vec3d(velocity.x, velocity.y, velocity.z), data, particle)
            return particle
        }

        fun count(type: String) = requests.count { it.type == type }

        override fun removeAll() = engine.clear()
    }

    private val PARTICLE_TYPES by lazy { VanillaRegistries.load(Versions["26.4"]!!, SimpleLatch(0)).particleType }

    fun session(): PlaySession {
        val session = SessionTestUtil.createSession(1)
        session.registries.particleType.parent = PARTICLE_TYPES
        session.world.entities.add(0, null, session.player)
        session.profiles.particle.status = ParticleStatuses.ALL
        return session
    }

    fun recorder(session: PlaySession, random: Random = Scripted()) = Recorder(random).also { session.world.particle = it }

    fun level(session: PlaySession, random: Random) {
        World::class.java.getDeclaredField("random").apply { isAccessible = true }.set(session.world, random)
    }

    fun type(session: PlaySession, id: String) = session.registries.particleType[minecraft(id)] ?: ParticleType(minecraft(id))

    fun data(session: PlaySession, id: String, values: Map<String, Any?>? = null): ParticleData {
        val type = type(session, id)
        return if (values == null) type.default() else CodecParticleData(type, values)
    }

    /** Creates a particle through its provider with the given engine and own sources. */
    fun create(session: PlaySession, id: String, x: Double, y: Double, z: Double, velocityX: Double = 0.0, velocityY: Double = 0.0, velocityZ: Double = 0.0, own: Random = Scripted(), engine: Random = Scripted(), data: ParticleData = data(session, id)): Particle? {
        return ParticleProviders.create(ParticleSpawn(session, session.world.particle, data, x, y, z, velocityX, velocityY, velocityZ, engine, own))
    }

    fun Particle.ticks(count: Int) = apply { repeat(count) { if (!removed) tick() } }
}
