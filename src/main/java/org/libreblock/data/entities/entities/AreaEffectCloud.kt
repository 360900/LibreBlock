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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sqrt

class AreaEffectCloud(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    /** entity/mob-tick-gaps 6.4. */
    override fun waterSplash(velocity: Vec3d, surface: Double) = Unit

    /** Area effect cloud client tick (entity/client-entities 49a). */
    override fun tick() {
        super.tick()
        baseTickFire()
        val waiting = isWaiting
        if (waiting && random.nextBoolean()) return
        val particle = particle ?: return
        val radius = radius
        val count = if (waiting) 2 else particleCount(radius)
        val spread = if (waiting) 0.2f else radius
        val position = physics.position
        repeat(count) {
            val angle = random.nextFloat() * (PI.toFloat() * 2.0f)
            val distance = sqrt(random.nextFloat()) * spread
            val at = Vec3d(position.x + VanillaMath.cos(angle) * distance, position.y, position.z + VanillaMath.sin(angle) * distance)
            when {
                particle.type.identifier == EntityEffects.ENTITY_EFFECT -> particle(EntityEffects.ENTITY_EFFECT, at, data = if (waiting && random.nextBoolean()) defaultParticle else particle, alwaysVisible = true)
                waiting -> particle(particle.type.identifier, at, data = particle, alwaysVisible = true)
                else -> {
                    val x = (0.5 - random.nextDouble()) * 0.15
                    val z = (0.5 - random.nextDouble()) * 0.15
                    particle(particle.type.identifier, at, Vec3d(x, 0.01f.toDouble(), z), particle, alwaysVisible = true)
                }
            }
        }
    }


    override var dimensions = Vec2f.EMPTY
        private set

    @get:SynchronizedEntityData
    val radius: Float by data(RADIUS_DATA, 3.0f)

    @get:SynchronizedEntityData
    val isWaiting: Boolean
        get() = data.getBoolean(WAITING_DATA, false)

    @get:SynchronizedEntityData
    val particle: ParticleData?
        get() = data.get(PARTICLE_DATA, null) ?: defaultParticle

    private val defaultParticle: ParticleData?
        get() = session.registries.particleType[minecraft("entity_effect")]?.let { CodecParticleData(it, mapOf("color" to -1)) }


    init {
        this::radius.observe(this, true) { this.dimensions = Vec2f(radius * 2, super.dimensions.y) }
    }

    companion object : EntityFactory<AreaEffectCloud> {
        fun particleCount(radius: Float) = ceil(PI.toFloat() * radius * radius).toInt()

        override val identifier = minecraft("area_effect_cloud")
        private val RADIUS_DATA = EntityDataField("AREA_EFFECT_CLOUD_RADIUS")
        private val WAITING_DATA = EntityDataField("AREA_EFFECT_CLOUD_WAITING")
        private val PARTICLE_DATA = EntityDataField("AREA_EFFECT_CLOUD_PARTICLE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): AreaEffectCloud {
            return AreaEffectCloud(session, entityType, data, position, rotation)
        }
    }
}
