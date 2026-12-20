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

package org.libreblock.physics.entities.living

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.primitive.d
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.properties.FluidWalker
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.audio.LandingSounds
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.flatten0
import org.libreblock.physics.PhysicsConstants
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.physics.handlers.movement.PowderSnowHandler
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.EntityPushPhysics.pushBy
import org.libreblock.physics.parts.JumpPhysics.addJumpVelocity
import org.libreblock.physics.parts.elytra.ElytraPhysics.travelElytra
import org.libreblock.physics.parts.input.InputPhysics.travelNormal
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.physics.parts.InsideBlocksPhysics.applyInsideBlocks
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import kotlin.math.abs

open class LivingEntityPhysics<E : LivingEntity>(entity: E) : EntityPhysics<E>(entity) {
    protected val powderSnow = PowderSnowHandler(this)
    open val canMove: Boolean get() = entity.health > 0.0
    val input = MovementInput()

    override val stepHeight: Float
        get() {
            val base = entity.attributes[MinecraftAttributes.STEP_HEIGHT].toFloat()
            return if (entity.primaryPassenger is org.libreblock.data.entities.entities.player.PlayerEntity) maxOf(base, 1.0f) else base
        }

    open val waterSlowdown: Float get() = if (entity.isSprinting) 0.9f else 0.8f
    open val skipsFluidStepOut: Boolean get() = false
    open fun canFloatWhileRidden(): Boolean = org.libreblock.data.entities.entities.properties.riding.VehicleEquipment.canFloatWhileRidden(entity)


    open var airSpeed = 0.02f
    open var movementSpeed = 0.0f

    protected var jumpingCooldown = 0

    open fun getActiveEyeHeight(pose: Poses) = eyeHeight
    open fun getEyeHeight(pose: Poses) = if (pose == Poses.SLEEPING) 0.2f else getActiveEyeHeight(pose)

    val swimHeight: Double get() = if (getEyeHeight(entity.pose ?: Poses.STANDING) < 0.4) 0.0 else 0.4


    private var controlled = false

    /** A mount the local player controls moves as the local player does (physics/movement 5, 75, 76, 115 and 116; physics/vehicles 1). */
    override val deferInsideBlocks get() = controlled
    override val localFluids get() = false

    override fun baseTick() {
        controlled = entity.clientControlled
        super.baseTick()
    }

    /** The base tick runs inside the entity's own base tick, so it is not run here. */
    override fun tick() {
        entity.bedPosition?.let { updateSleepPosition(it) }
        tickMovement()
    }

    open fun jump() {
        addJumpVelocity()
        jumpingCooldown = 10
    }

    override fun fall(movement: Double, onGround: Boolean, state: BlockState?, landingPosition: BlockPosition) {
        if (submersion[WaterFluid] <= 0.0) {
            submersion.updateWater()
        }
        super.fall(movement, onGround, state, landingPosition)
    }

    fun doesNotCollide(offset: Vec3d): Boolean {
        val aabb = aabb?.offset(offset) ?: return false
        return entity.session.world.isSpaceEmpty(entity, aabb, positionInfo.chunk, fluids = true, entities = true)
    }

    fun getEffectiveGravity(vertical: Double): Double {
        if (!entity.hasGravity) return 0.0
        val gravity = entity.attributes[MinecraftAttributes.GRAVITY]
        if (vertical <= 0.0 && entity.effects[MovementEffect.SlowFalling] != null) return minOf(gravity, PhysicsConstants.SLOW_FALLING_GRAVITY)
        return gravity
    }

    override fun getGravity(vertical: Double) = getEffectiveGravity(vertical)

    fun getDrag(base: Float): Float {
        val modifier = entity.attributes[MinecraftAttributes.AIR_DRAG_MODIFIER].toFloat()
        return (1.0f - (1.0f - base) * modifier).coerceIn(0.0f, 1.0f)
    }

    override fun getVerticalDrag() = getDrag(PhysicsConstants.AIR_RESISTANCEf).toDouble()

    override fun getRestitution(state: BlockState?, landing: Boolean, before: Double): Double {
        val bounciness = entity.attributes[MinecraftAttributes.BOUNCINESS]
        if (!landing) return if (state == null && entity.isSneaking) 0.0 else bounciness
        if (-before <= getEffectiveGravity(before) || entity.isSneaking) return 0.0
        if (state == null) return bounciness
        if (state.isIn(entity.session.tags, SUPPRESSES_BOUNCE)) return 0.0
        return maxOf(bounciness, state.block.base.bounce.toDouble())
    }

    override fun getVelocityMultiplier(): Float {
        val feet = positionInfo.state
        var factor = feet?.block?.velocity ?: 1.0f
        if (factor == 1.0f && feet?.block !is BubbleColumnBlock && !(feet?.block is FluidBlock && feet.block.fluid is WaterFluid)) {
            factor = getOnState(FRICTION_OFFSET)?.block?.velocity ?: 1.0f
        }
        val efficiency = entity.attributes[MinecraftAttributes.MOVEMENT_EFFICIENCY].toFloat()
        return factor + efficiency * (1.0f - factor)
    }


    open fun travel(input: MovementInput) {
        if (!entity.clientControlled && this !is LocalPlayerPhysics) return
        if (entity.effects[MovementEffect.SlowFalling] != null || entity.effects[MovementEffect.Levitation] != null) {
            fallDistance = 0.0f
        }
        val falling = velocity.y <= 0.0
        val gravity = getEffectiveGravity(velocity.y)
        val state = this.positionInfo.state
        val fluid = state?.block?.nullCast<FluidHolder>()?.fluid
        val canWalkOn = fluid != null && entity is FluidWalker && entity.canWalkOnFluid(fluid, state)

        val primaryFluid = submersion.primaryFluid
        when {
            canJumpOrSwim && !canWalkOn && primaryFluid != null -> {
                primaryFluid.travel(this, input, gravity, falling)
                if (entity.attachment.passengers.isNotEmpty() && canFloatWhileRidden() && floatableHeight() > swimHeight) {
                    velocity.y += SWIM_UPWARDS
                }
            }
            entity.isFlyingWithElytra && isClimbing() -> {
                entity.isFlyingWithElytra = false
                travelNormal(input)
            }

            entity.isFlyingWithElytra -> travelElytra(gravity)
            else -> travelNormal(input)
        }
    }

    private fun floatableHeight() = entity.session.tags.tag(MinecraftTagTypes.FLUID, ENTITY_FLOATABLE)?.maxOfOrNull { submersion[it] } ?: 0.0

    protected fun tryJump() {
        if (!input.jumping || !canJumpOrSwim) {
            jumpingCooldown = 0
            return
        }
        val threshold = if (onGround) swimHeight else 0.0
        if (submersion.heights.values.any { it > threshold }) {
            this.velocity.y += SWIM_UPWARDS
        } else if (onGround && jumpingCooldown == 0) {
            jump()
        }
    }

    /** Ridden rotation; the old, body and head yaw follow the new yaw (physics/vehicles 25, 28, 34 and 38). */
    protected fun setRiddenRotation(yaw: Float, pitch: Float) {
        forceSetRotation(EntityRotation(yaw, pitch))
        oldRotation = EntityRotation(yaw, oldRotation.pitch)
        entity.bodyYaw = yaw
        forceSetHeadYaw(yaw)
    }

    override fun land(state: BlockState?, distance: Double) {
        if (entity.clientControlled) LandingSounds.vehicle(entity, state, distance)
    }

    protected open fun updateGliding() = Unit
    protected open fun push() {
        val physics = entity.session.player.physics
        if (physics !is LocalPlayerPhysics) return
        physics.pushBy(entity)
    }

    /** Whether the client simulates this entity's movement. Unlike authority, this ends when a mount dies. */
    private val simulatesMovement: Boolean
        get() = entity.isSimulated && (entity.simulatedEverywhere || entity is PlayerEntity || entity.health > 0.0)

    /** Drag of the shared AI step (entity/interpolation-tracking 29d). */
    fun drag() {
        if (entity.interpolator?.interpolating != true && !simulatesMovement) velocity *= PhysicsConstants.AIR_RESISTANCE
    }

    /** Velocity zeroing of the shared AI step (entity/interpolation-tracking 29d). */
    fun zero() {
        if (this is PlayerPhysics) {
            if (velocity.x * velocity.x + velocity.z * velocity.z < 9.0E-6) {
                velocity.x = 0.0
                velocity.z = 0.0
            }
            if (abs(velocity.y) < 0.003) velocity.y = 0.0
        } else {
            velocity.flatten0()
        }
    }

    open fun tickMovement() {
        if (jumpingCooldown > 0) {
            jumpingCooldown--
        }
        drag()
        entity.tickHeadLerp()
        zero()

        if (!canMove) input.reset()
        tryJump()
        if (this !is LocalPlayerPhysics) this.input.applyAirResistance()
        updateGliding()

        travel(this.input)
        if (deferInsideBlocks) {
            if (!(this is PlayerPhysics<*> && movesAsSpectator)) applyInsideBlocks()
        } else if (entity.isLocallyAuthoritative) {
            checkBlockCollisions()
        }
        entity.updateWalkAnimation()
        push()

        powderSnow.tick()
    }

    private fun updateSleepPosition(position: BlockPosition) {
        forceTeleport(Vec3d(position.x + 0.5, position.y + 0.6875, position.z + 0.5))
    }

    override fun tickRiding() {
        super.tickRiding()
        fallDistance = 0.0f
    }

    private companion object {
        val SWIM_UPWARDS = 0.04f.d
        val SUPPRESSES_BOUNCE = minecraft("suppresses_bounce")
        val ENTITY_FLOATABLE = minecraft("entity_floatable")
    }
}
