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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.protocol.network.session.play.PlaySession

class AreaEffectCloud(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {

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
        override val identifier = minecraft("area_effect_cloud")
        private val RADIUS_DATA = EntityDataField("AREA_EFFECT_CLOUD_RADIUS")
        private val WAITING_DATA = EntityDataField("AREA_EFFECT_CLOUD_WAITING")
        private val PARTICLE_DATA = EntityDataField("AREA_EFFECT_CLOUD_PARTICLE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): AreaEffectCloud {
            return AreaEffectCloud(session, entityType, data, position, rotation)
        }
    }
}
