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
package org.libreblock.data.entities.entities.animal.water

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.projectile.ProjectileMotion
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.PlaySession

abstract class AbstractNautilus(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : TamableAnimal(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val isDashing: Boolean
        get() = data.getBoolean(DASHING_DATA, false)

    private var dashCooldown = 0

    init {
        data.observe<Any>(DASHING_DATA) { if (age > 0 && dashCooldown == 0) dashCooldown = 40 }
    }

    /** Nautilus client tick (entity/mob-client-ticks 44). */
    override fun tick() {
        super.tick()
        if (isDashing && dashCooldown < 35) data[DASHING_DATA] = false
        if (dashCooldown > 0) dashCooldown--
        if (!inWater) return
        val speed = physics.velocity.length()
        if (random.nextFloat() >= (speed * 2.0).coerceIn(0.15f.toDouble(), 1.0)) return
        val rotation = physics.rotation
        val look = EntityEffects.viewVector(rotation.pitch.coerceIn(-10.0f, 10.0f), rotation.yaw)
        val spread = random.nextDouble() * 0.8 * (1.0 + speed)
        val position = physics.position
        particle(ProjectileMotion.BUBBLE, Vec3d(position.x - look.x * 1.1, position.y - look.y + 0.25, position.z - look.z * 1.1), Vec3d((random.nextFloat() - 0.5) * spread, (random.nextFloat() - 0.5) * spread, (random.nextFloat() - 0.5) * spread))
    }

    companion object {
        private val DASHING_DATA = EntityDataField("NAUTILUS_DASHING")
    }
}
