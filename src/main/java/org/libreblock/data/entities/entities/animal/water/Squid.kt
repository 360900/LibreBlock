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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Ageable
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.ApproxMath
import kotlin.math.abs
import kotlin.math.sqrt

open class Squid(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : WaterAnimal(session, entityType, data, position, rotation), Ageable {
    var tentacleMovement = 0.0f
    var oldTentacleMovement = 0.0f
        private set
    var tentacleAngle = 0.0f
        private set
    var oldTentacleAngle = 0.0f
        private set
    var bodyPitch = 0.0f
        private set
    var oldBodyPitch = 0.0f
        private set
    var bodyRoll = 0.0f
        private set
    var oldBodyRoll = 0.0f
        private set
    var rotateSpeed = 0.0f
    val tentacleSpeed = 1.0f / (random.nextFloat() + 1.0f) * 0.2f

    /** Squid client movement step (entity/mob-client-ticks 22). */
    override fun movementStep() {
        tickDandelion()
        super.movementStep()
        oldBodyPitch = bodyPitch
        oldBodyRoll = bodyRoll
        oldTentacleMovement = tentacleMovement
        oldTentacleAngle = tentacleAngle
        tentacleMovement += tentacleSpeed
        if (tentacleMovement > Math.PI * 2.0) tentacleMovement = VanillaMath.PI * 2.0f
        if (!inWater) {
            tentacleAngle = abs(VanillaMath.sin(tentacleMovement)) * VanillaMath.PI * 0.25f
            bodyPitch += (-90.0f - bodyPitch) * 0.02f
            return
        }
        if (tentacleMovement < VanillaMath.PI) {
            val s = tentacleMovement / VanillaMath.PI
            tentacleAngle = VanillaMath.sin(s * s * VanillaMath.PI) * VanillaMath.PI * 0.25f
            if (s > 0.75) rotateSpeed = 1.0f else rotateSpeed *= 0.8f
        } else {
            tentacleAngle = 0.0f
            rotateSpeed *= 0.99f
        }
        val velocity = physics.velocity
        bodyYaw += (-ApproxMath.atan2(velocity.x, velocity.z).toFloat() * RADIANS_TO_DEGREES - bodyYaw) * 0.1f
        physics.forceSetRotation(EntityRotation(bodyYaw, physics.rotation.pitch))
        bodyRoll += VanillaMath.PI * rotateSpeed * 1.5f
        bodyPitch += (-ApproxMath.atan2(sqrt(velocity.x * velocity.x + velocity.z * velocity.z), velocity.y).toFloat() * 180.0f / VanillaMath.PI - bodyPitch) * 0.1f
    }

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            19 -> tentacleMovement = 0.0f
            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    override val isBaby: Boolean
        get() = data.getBoolean(AgeableMob.BABY, false)

    @get:SynchronizedEntityData
    override var ageLocked: Boolean
        get() = data.getBoolean(AgeableMob.AGE_LOCKED, false)
        set(value) {
            data[AgeableMob.AGE_LOCKED] = value
        }

    override var dandelionCooldown = 0

    override val isBabyForSize: Boolean get() = isBaby

    init {
        data.observe<Any>(AgeableMob.BABY) { refreshDimensions() }
    }

    companion object : EntityFactory<Squid> {
        override val identifier = minecraft("squid")
        private const val RADIANS_TO_DEGREES = (180.0 / Math.PI).toFloat()

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Squid {
            return Squid(session, entityType, data, position, rotation)
        }
    }
}
