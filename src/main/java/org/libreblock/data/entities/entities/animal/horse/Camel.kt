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
package org.libreblock.data.entities.entities.animal.horse

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.EntityEffects.mutedSound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.Animal
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.vehicle.horse.CamelPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

open class Camel(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractHorse(session, entityType, data, position, rotation) {
    override val walkFactor: Float get() = 0.2f

    override fun walkTarget(distance: Float) = if (pose == Poses.STANDING && !dash.started) min(distance * 6.0f, 1.0f) else 0.0f

    override val isTame: Boolean get() = true
    override val canSprint: Boolean get() = true
    override val canJump: Boolean get() = isSaddled && !refusesToMove
    override val jumpCooldown: Int get() = dashCooldown

    @get:SynchronizedEntityData
    var dashing: Boolean
        get() = data.get(DASHING_DATA, false)
        set(value) {
            data[DASHING_DATA] = value
        }

    @get:SynchronizedEntityData
    var lastPoseTick: Long
        get() = data.get(LAST_POSE_TICK_DATA, 0L)
        set(value) {
            data[LAST_POSE_TICK_DATA] = value
        }

    override fun createPhysics() = CamelPhysics(this)

    override fun physics(): CamelPhysics = super.physics().unsafeCast()

    val isCamelSitting: Boolean get() = lastPoseTick < 0L
    val poseTime: Long get() = session.world.time.age - abs(lastPoseTick)
    val inPoseTransition: Boolean get() = poseTime < if (isCamelSitting) SIT_TRANSITION else STAND_TRANSITION
    val refusesToMove: Boolean get() = isCamelSitting || inPoseTransition

    override val maxHeadTurn: Float get() = 30.0f

    override val quadLeash: QuadLeash? get() = QuadLeash.CAMEL

    private val ageScale: Float get() = if (isBabyForSize) 0.6f else 1.0f

    override fun leashOffset(partial: Float): Vec3d = leashOffset(frontAnchorHeight(partial) - 0.2f * ageScale, 0.56f * dimensions.x)

    /** Front anchor height (entity/client-entities 60). */
    fun frontAnchorHeight(partial: Float) = dimensions.y - (if (isBabyForSize) 0.09375f else 0.375f) + poseOffset(partial, true, ageScale)

    override val rears: Boolean get() = false

    /** entity/mob-tick-gaps 17.3. */
    override fun reachesRidingStep(player: PlayerEntity) = isAlive && !(player.isSneaking && !isBaby) && attachment.passengers.size < 2 && !isBaby

    /** entity/interpolation-tracking 38d. */
    override fun passengerAttachment(passenger: Entity): Vec3d {
        val front = attachment.indexOf(passenger) <= 0
        val scale = attachmentScale
        var z = 0.5f
        if (attachment.passengers.size > 1) {
            if (!front) z = -0.7f
            if (passenger is Animal) z += 0.2f
        }
        val height = if (removed) 0.01f else (dimensions.y.toDouble() - (if (isBabyForSize) 0.09375 else 0.375) + poseOffset(0.0f, front, scale).toDouble()).toFloat()
        return EntityAttachments.rotate(Vec3d(0.0, height.toDouble(), (z * scale).toDouble()), physics.rotation.yaw)
    }

    /** Sitting and pose transition offset of a seat. */
    private fun poseOffset(partial: Float, front: Boolean, k: Float): Float {
        val standing = 1.43f * k
        val vertical = standing - 0.2f * k
        val bottom = standing - vertical
        val sitting = isCamelSitting
        val time = poseTime
        if (!inPoseTransition) return if (sitting) bottom else 0.0f
        val duration = if (sitting) SIT_TRANSITION else STAND_TRANSITION
        val half = if (sitting) 28.0f else if (front) 24.0f else 32.0f
        val flex = if (sitting) (if (front) 0.5f else 0.1f) else if (front) 0.6f else 0.35f
        val u = (time + partial).coerceIn(0.0f, duration.toFloat())
        val first = u < half
        val part = if (first) u / half else (u - half) / (duration - half)
        val flexed = standing - flex * vertical
        return when {
            sitting && first -> EntityAngles.lerp(part, standing, flexed)
            sitting -> EntityAngles.lerp(part, flexed, bottom)
            first -> EntityAngles.lerp(part, bottom - standing, bottom - flexed)
            else -> EntityAngles.lerp(part, bottom - flexed, 0.0f)
        }
    }

    override fun useBodyControl() = !refusesToMove

    override fun tickAfterBody() {
        if (refusesToMove) clampHeadToBody(maxHeadTurn)
    }

    override val dimensions: Vec2f
        get() = when {
            isBabyForSize && pose == Poses.SITTING -> BABY_SITTING * sizeScale
            isBabyForSize -> super.dimensions
            pose == Poses.SITTING -> SITTING * sizeScale
            else -> super.dimensions
        }

    override val eyeHeight: Float
        get() = when {
            isBabyForSize && pose == Poses.SITTING -> BABY_SITTING_EYE * sizeScale
            isBabyForSize -> super.eyeHeight
            pose == Poses.SITTING -> SITTING_EYE * sizeScale
            else -> super.eyeHeight
        }


    var dashCooldown = 0
    private var idleTimeout = 0
    val idle = AnimationState()
    val sit = AnimationState()
    val sitPose = AnimationState()
    val sitUp = AnimationState()
    val dash = AnimationState()

    init {
        data.observe<Any>(DASHING_DATA) { if (age > 0 && dashCooldown == 0) dashCooldown = 55 }
    }

    private val inLiquid: Boolean get() = physics.submersion.heights.values.any { it > 0.0 }

    /** Camel client tick (entity/mob-client-ticks 44). */
    override fun tick() {
        super.tick()
        if (dashing && dashCooldown < 50 && (physics.onGround || inLiquid || attachment.vehicle != null)) data[DASHING_DATA] = false
        if (dashCooldown > 0 && --dashCooldown == 0) mutedSound()
        if (idleTimeout <= 0) {
            idleTimeout = random.nextInt(40) + 80
            idle.start(age)
        } else {
            idleTimeout--
        }
        val sitting = isCamelSitting
        val time = poseTime
        if ((time < 0) != sitting) {
            sitUp.stop()
            dash.stop()
            if (sitting && time in 0 until SIT_TRANSITION) sit.startIfStopped(age) else sitPose.startIfStopped(age)
        } else {
            sit.stop()
            sitPose.stop()
            dash.animateWhen(dashing, age)
            sitUp.animateWhen(inPoseTransition && time >= 0, age)
        }
        if (sitting && inWater) {
            data[Entity.POSE_DATA] = Poses.STANDING
            data[LAST_POSE_TICK_DATA] = max(0L, session.world.time.age - STAND_TRANSITION - 1)
        }
    }

    companion object : EntityFactory<Camel> {
        override val identifier = minecraft("camel")
        const val SIT_TRANSITION = 40
        const val STAND_TRANSITION = 52
        private val DASHING_DATA = EntityDataField("DASHING")
        private val LAST_POSE_TICK_DATA = EntityDataField("LAST_POSE_TICK")
        private val SITTING = Vec2f(1.7f, 0.94500005f)
        private val SITTING_EYE = 0.845f
        private val BABY_SITTING = Vec2f(0.95f, 0.425f)
        private val BABY_SITTING_EYE = 0.41f


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Camel {
            return Camel(session, entityType, data, position, rotation)
        }
    }
}
