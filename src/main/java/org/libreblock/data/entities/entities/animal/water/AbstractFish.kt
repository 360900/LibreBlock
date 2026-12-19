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
package org.libreblock.data.entities.entities.animal.water

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityEffects.voicePitch
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.PlaySession

abstract class AbstractFish(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : WaterAnimal(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val isFromBucket: Boolean
        get() = data.getBoolean(IS_FROM_BUCKED_DATA, false)

    /** Out-of-water hop (entity/mob-client-ticks 43). */
    override fun movementStep() {
        if (!inWater && physics.onGround && physics.verticalCollision) {
            physics.velocity += Vec3d(((random.nextFloat() * 2.0f - 1.0f) * 0.05f).toDouble(), 0.4, ((random.nextFloat() * 2.0f - 1.0f) * 0.05f).toDouble())
            setOnGround(false)
            entitySound(null, 1.0f, voicePitch())
        }
        super.movementStep()
    }

    companion object {
        private val IS_FROM_BUCKED_DATA = EntityDataField("ABSTRACT_FISH_FROM_BUCKET")
    }
}
