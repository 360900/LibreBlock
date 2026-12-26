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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.particle.types.*
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** One provider call of spec `rendering/particles`: the option, the requested point and velocity, the engine source and the new particle's own source. */
class ParticleSpawn(
    val session: PlaySession,
    val renderer: AbstractParticleRenderer?,
    val data: ParticleData,
    val x: Double, val y: Double, val z: Double,
    val velocityX: Double, val velocityY: Double, val velocityZ: Double,
    val engine: Random,
    val own: Random,
) {
    val type get() = data.type
    val velocity get() = Vec3d(velocityX, velocityY, velocityZ)
    val definitions get() = renderer?.definitions ?: ParticleDefinitions.DEFAULT
    val sprites get() = definitions.require(type.identifier)

    operator fun get(key: String): Any? = (data as? CodecParticleData)?.values?.get(key)
    fun int(key: String) = (this[key] as? Number)?.toInt() ?: 0
    fun float(key: String) = (this[key] as? Number)?.toFloat() ?: 0.0f
    fun double(key: String) = (this[key] as? Number)?.toDouble() ?: 0.0
}

typealias ParticleProvider = (ParticleSpawn) -> Particle?

object ParticleProviders {
    private val PROVIDERS: Map<ResourceLocation, ParticleProvider> = listOf(
        HeartParticles.PROVIDERS, BubbleParticles.PROVIDERS, WaterDropParticles.PROVIDERS, SimpleParticles.PROVIDERS, CritParticles.PROVIDERS,
        ExplosionParticles.PROVIDERS, SmokeParticles.PROVIDERS, SuspendedParticles.PROVIDERS, LeafParticles.PROVIDERS, DripParticles.PROVIDERS,
        PortalParticles.PROVIDERS, FireworkParticles.PROVIDERS, SculkParticles.PROVIDERS, OtherParticles.PROVIDERS, DustParticles.PROVIDERS, FlameParticles.PROVIDERS,
    ).flatMap { it.entries }.associate { minecraft(it.key) to it.value }

    /** Makes the table ahead of the first particle */
    fun load() {
        PROVIDERS
    }

    operator fun contains(type: ResourceLocation) = type in PROVIDERS

    fun create(spawn: ParticleSpawn): Particle? {
        val particle = PROVIDERS[spawn.type.identifier]?.invoke(spawn)
        if (particle is BillboardParticle && particle.sprites == null) particle.sprites = spawn.definitions[spawn.type.identifier]
        return particle
    }
}
