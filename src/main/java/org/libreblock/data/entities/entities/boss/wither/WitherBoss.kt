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
package org.libreblock.data.entities.entities.boss.wither

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.colorData
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.monster.Monster
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.atan2
import kotlin.math.sqrt

class WitherBoss(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val centerHeadTargetEntityId: Int?
        get() = data.get(CENTER_TARGET_DATA, null)

    @get:SynchronizedEntityData
    val leftHeadTargetEntityId: Int?
        get() = data.get(LEFT_TARGET_DATA, null)

    @get:SynchronizedEntityData
    val rightHeadTargetEntityId: Int?
        get() = data.get(RIGHT_TARGET_DATA, null)

    @get:SynchronizedEntityData
    val invulnerableTime: Int
        get() = data.get(INVULNERABILITY_TIME_DATA, 0)


    val isPowered: Boolean get() = health <= attributes[MinecraftAttributes.MAX_HEALTH] / 2.0

    val sideYaw = FloatArray(2)
    val sidePitch = FloatArray(2)
    val oldSideYaw = FloatArray(2)
    val oldSidePitch = FloatArray(2)

    /** Head anchor of head [index]: 0 center, 1 right, 2 left (entity/mob-client-ticks 16). */
    fun headAnchor(index: Int): Vec3d {
        val position = physics.position
        val scale = sizeScale
        if (index == 0) return Vec3d(position.x, position.y + 3.0 * scale, position.z)
        val angle = (bodyYaw + 180 * (index - 1)) * VanillaMath.DEGREES_TO_RADIANS
        return Vec3d(position.x + VanillaMath.cos(angle) * 1.3 * scale, position.y + 2.2 * scale, position.z + VanillaMath.sin(angle) * 1.3 * scale)
    }

    private fun step(current: Float, target: Float, max: Float) = current + EntityAngles.wrap(target - current).coerceIn(-max, max)

    private fun tickHeads() {
        val targets = arrayOf(leftHeadTargetEntityId, rightHeadTargetEntityId)
        for (i in 0 until 2) {
            oldSideYaw[i] = sideYaw[i]
            oldSidePitch[i] = sidePitch[i]
            val target = targets[i]?.takeIf { it > 0 }?.let { session.world.entities[it] }
            if (target == null) {
                sideYaw[i] = step(sideYaw[i], bodyYaw, 10.0f)
                continue
            }
            val anchor = headAnchor(i + 1)
            val position = target.physics.position
            val x = position.x - anchor.x
            val y = position.y + target.eyeHeight - anchor.y
            val z = position.z - anchor.z
            val yaw = (atan2(z, x) * (180.0 / Math.PI)).toFloat() - 90.0f
            val pitch = (-(atan2(y, sqrt(x * x + z * z)) * (180.0 / Math.PI))).toFloat()
            sidePitch[i] = step(sidePitch[i], pitch, 40.0f)
            sideYaw[i] = step(sideYaw[i], yaw, 10.0f)
        }
    }

    private fun around(anchor: Vec3d, radius: Float) = Vec3d(anchor.x + random.nextGaussian() * radius, anchor.y + random.nextGaussian() * radius, anchor.z + random.nextGaussian() * radius)

    private fun tickParticles() {
        val scale = sizeScale
        val radius = 0.3f * scale
        val powered = isPowered
        for (index in 0 until 3) {
            val anchor = headAnchor(index)
            particle(EntityEffects.SMOKE, around(anchor, radius))
            if (powered && session.world.random.nextInt(4) == 0) particle(EntityEffects.ENTITY_EFFECT, around(anchor, radius), data = colorData(EntityEffects.ENTITY_EFFECT, POWERED_COLOR))
        }
        if (invulnerableTime <= 0) return
        val height = 3.3f * scale
        val position = physics.position
        repeat(3) {
            val x = position.x + random.nextGaussian()
            val y = position.y + random.nextFloat() * height
            particle(EntityEffects.ENTITY_EFFECT, Vec3d(x, y, position.z + random.nextGaussian()), data = colorData(EntityEffects.ENTITY_EFFECT, INVULNERABLE_COLOR))
        }
    }

    /** Wither client movement step (entity/mob-client-ticks 16). */
    override fun movementStep() {
        val velocity = physics.velocity
        velocity.y *= 0.6
        if (velocity.x * velocity.x + velocity.z * velocity.z > 0.05) physics.forceSetRotation(EntityRotation((atan2(velocity.z, velocity.x) * (180.0 / Math.PI)).toFloat() - 90.0f, physics.rotation.pitch))
        super.movementStep()
        tickHeads()
        tickParticles()
    }

    companion object : EntityFactory<WitherBoss> {
        private val POWERED_COLOR = 0xFFB2B27F.toInt()
        private val INVULNERABLE_COLOR = 0xFFB2B2E5.toInt()
        override val identifier = minecraft("wither")
        private val CENTER_TARGET_DATA = EntityDataField("WITHER_BOSS_CENTER_HEAD_TARGET_ENTITY_ID")
        private val LEFT_TARGET_DATA = EntityDataField("WITHER_BOSS_LEFT_HEAD_TARGET_ENTITY_ID")
        private val RIGHT_TARGET_DATA = EntityDataField("WITHER_BOSS_RIGHT_HEAD_TARGET_ENTITY_ID")
        private val INVULNERABILITY_TIME_DATA = EntityDataField("WITHER_BOSS_INVULNERABLE_TIME")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): WitherBoss {
            return WitherBoss(session, entityType, data, position, rotation)
        }
    }
}
