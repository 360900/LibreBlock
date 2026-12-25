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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityEffects.randomX
import org.libreblock.data.entities.EntityEffects.randomY
import org.libreblock.data.entities.EntityEffects.randomZ
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.atan2
import kotlin.math.sqrt

open class Guardian(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {
    override val ambientSoundInterval: Int get() = 160

    @get:SynchronizedEntityData
    val isMoving: Boolean
        get() = data.getBoolean(IS_MOVING_DATA, false)

    @get:SynchronizedEntityData
    val _target: Int?
        get() = data.get(TARGET_DATA, null)

    private var cached: LivingEntity? = null

    /** Attack target, resolved once per target id. */
    val target: LivingEntity?
        get() {
            val id = _target ?: 0
            if (id == 0) return null
            cached?.let { return it }
            return (session.world.entities[id] as? LivingEntity)?.also { cached = it }
        }

    open val attackDuration: Int get() = 80
    protected open val flopSound get() = FLOP

    /** Client ticks since the synced attack target last changed, capped at [attackDuration], while it is set (sound/engine 6.7). */
    var clientAttackTime = 0
    var tail = random.nextFloat()
    var oldTail = tail
        private set
    var tailSpeed = 0.0f
    var spikes = 0.0f
    var oldSpikes = 0.0f
        private set
    private var touchedGround = false

    init {
        data.observe<Any>(TARGET_DATA) {
            clientAttackTime = 0
            cached = null
        }
    }

    fun tail(partial: Float) = EntityAngles.lerp(partial, oldTail, tail)
    fun spikes(partial: Float) = EntityAngles.lerp(partial, oldSpikes, spikes)
    fun beamProgress(partial: Float) = (clientAttackTime + partial) / attackDuration

    private fun supportsStanding(): Boolean {
        val state = session.world[physics.positionInfo.position + Directions.DOWN] ?: return false
        return state.stateFlags?.isFaceSturdy(Directions.UP) ?: (BlockStateFlags.FULL_COLLISION in state.flags)
    }

    private fun tickBeam() {
        if ((_target ?: 0) == 0) return
        if (clientAttackTime < attackDuration) clientAttackTime++
        val target = target ?: return
        val position = physics.position
        val eye = position.y + eyeHeight
        val to = target.physics.position
        val x = to.x - position.x
        val z = to.z - position.z
        val look = to.y + target.eyeHeight - eye
        physics.setRotation(physics.rotation.yaw, 0.0f)
        setHeadRotation(step(physics.headYaw, (atan2(z, x) * (180.0 / Math.PI)).toFloat() - 90.0f, 90.0f))
        physics.setRotation(physics.rotation.yaw, step(0.0f, (-(atan2(look, sqrt(x * x + z * z)) * (180.0 / Math.PI))).toFloat(), 90.0f))
        val progress = (clientAttackTime / attackDuration.toFloat()).toDouble()
        val y = to.y + target.dimensions.y * 0.5 - eye
        val distance = sqrt(x * x + y * y + z * z)
        if (!distance.isFinite()) return
        var s = random.nextDouble()
        while (s < minOf(distance, MAX_BUBBLE_DISTANCE)) {
            s += 1.8 - progress + random.nextDouble() * (1.7 - progress)
            particle(ProjectileMotion.BUBBLE, Vec3d(position.x + x / distance * s, eye + y / distance * s, position.z + z / distance * s))
        }
    }

    private fun step(current: Float, target: Float, max: Float) = current + VanillaMath.wrapDegrees(target - current).coerceIn(-max, max)

    /** Guardian client movement step (entity/mob-client-ticks 18). */
    override fun movementStep() {
        if (isAlive) {
            val velocity = physics.velocity
            val water = inWater
            val moving = isMoving
            oldTail = tail
            when {
                !water -> {
                    tailSpeed = 2.0f
                    if (velocity.y > 0.0 && touchedGround && !isSilent) localSound(flopSound, physics.position, 1.0f, 1.0f)
                    touchedGround = velocity.y < 0.0 && supportsStanding()
                }
                moving -> if (tailSpeed < 0.5f) tailSpeed = 4.0f else tailSpeed += (0.5f - tailSpeed) * 0.1f
                else -> tailSpeed += (0.125f - tailSpeed) * 0.2f
            }
            tail += tailSpeed
            oldSpikes = spikes
            when {
                !water -> spikes = random.nextFloat()
                moving -> spikes += (0.0f - spikes) * 0.25f
                else -> spikes += (1.0f - spikes) * 0.06f
            }
            if (moving && water) {
                val view = EntityEffects.viewVector(physics.oldRotation.pitch, oldHeadYaw)
                repeat(2) { particle(ProjectileMotion.BUBBLE, Vec3d(randomX(0.5) - view.x * 1.5, randomY() - view.y * 1.5, randomZ(0.5) - view.z * 1.5)) }
            }
            tickBeam()
            if (water) {
                data[AIR_SUPPLY_DATA] = 300
            } else if (physics.onGround) {
                velocity += Vec3d(((random.nextFloat() * 2.0f - 1.0f) * 0.4f).toDouble(), 0.5, ((random.nextFloat() * 2.0f - 1.0f) * 0.4f).toDouble())
                physics.setRotation(random.nextFloat() * 360.0f, physics.rotation.pitch)
                setOnGround(false)
            }
            if ((_target ?: 0) != 0) physics.setRotation(physics.headYaw, physics.rotation.pitch)
        }
        super.movementStep()
    }

    companion object : EntityFactory<Guardian> {
        override val identifier = minecraft("guardian")
        private val IS_MOVING_DATA = EntityDataField("GUARDIAN_IS_MOVING")
        private val TARGET_DATA = EntityDataField("GUARDIAN_TARGET_ENTITY_ID")
        private val FLOP = minecraft("entity.guardian.flop")
        private const val MAX_BUBBLE_DISTANCE = 1024.0


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Guardian {
            return Guardian(session, entityType, data, position, rotation)
        }
    }
}
