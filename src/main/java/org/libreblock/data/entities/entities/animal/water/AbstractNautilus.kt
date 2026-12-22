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
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.mutedSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.projectile.ProjectileMotion
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.entities.entities.properties.riding.PlayerRideableJumping
import org.libreblock.data.entities.entities.properties.riding.Saddleable
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.physics.entities.living.animal.NautilusPhysics
import org.libreblock.protocol.network.session.play.PlaySession

abstract class AbstractNautilus(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : TamableAnimal(session, entityType, data, position, rotation), Saddleable, PlayerRideableJumping {

    override val hasCustomInventory: Boolean get() = true

    override val isSaddled: Boolean
        get() = VehicleEquipment.hasValidSaddle(this)

    override val primaryPassenger: Entity?
        get() = if (isSaddled) attachment.firstPassenger as? PlayerEntity else null

    override val canJump: Boolean get() = isSaddled
    override val jumpCooldown: Int get() = dashCooldown
    override fun onPlayerJump(strength: Int) = physics().onPlayerJump(strength)

    @get:SynchronizedEntityData
    var isDashing: Boolean
        get() = data.getBoolean(DASHING_DATA, false)
        set(value) {
            data[DASHING_DATA] = value
        }

    override fun createPhysics() = NautilusPhysics(this)

    override fun physics(): NautilusPhysics = super.physics().unsafeCast()

    var dashCooldown = 0

    init {
        data.observe<Any>(DASHING_DATA) { if (age > 0 && dashCooldown == 0) dashCooldown = 40 }
    }

    /** Nautilus client tick (entity/mob-client-ticks 44). */
    override fun tick() {
        super.tick()
        if (isDashing && dashCooldown < 35) data[DASHING_DATA] = false
        if (dashCooldown > 0 && --dashCooldown == 0) mutedSound()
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
        val DASHING_DATA = EntityDataField("NAUTILUS_DASHING")
    }
}
