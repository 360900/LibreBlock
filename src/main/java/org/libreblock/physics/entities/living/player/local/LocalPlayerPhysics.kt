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

package org.libreblock.physics.entities.living.player.local

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.math.simple.DoubleMath.floor
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.primitive.d
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.local.MovementPacketSender
import org.libreblock.data.entities.entities.properties.riding.InputSteerable
import org.libreblock.data.entities.entities.properties.riding.PlayerRideableJumping
import org.libreblock.data.registries.blocks.shapes.collision.CollisionPredicate
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.audio.LandingSounds
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.camera.fog.FogCalculator
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.physics.handlers.movement.SneakAdjuster
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.AutoJumpPhysics.updateAutoJump
import org.libreblock.physics.parts.JumpPhysics.addJumpVelocity
import org.libreblock.physics.parts.OutOfBlockPusher.tryPushOutOfBlock
import org.libreblock.physics.parts.climbing.ClimbablePhysics
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.physics.parts.elytra.ElytraPhysics.tickElytra
import org.libreblock.protocol.via.ViaTranslation
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt
import java.util.Collections
import java.util.IdentityHashMap

class LocalPlayerPhysics(entity: LocalPlayerEntity) : PlayerPhysics<LocalPlayerEntity>(entity), SneakAdjuster, ClimbablePhysics, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    val sender = MovementPacketSender(this)
    private var ticked = false

    override val fluidPushable: Boolean get() = !entity.abilities.flying
    override val canJumpOrSwim: Boolean get() = !entity.abilities.flying
    override val deferInsideBlocks get() = true
    override val localFluids get() = true

    var keys = PlayerMovementInput()
        private set
    var moveVector = Vec2f.EMPTY
        private set
    var crouching = false
        private set
    var wasEyeInWater = false
        private set
    var waterVisionTime = 0
        private set
    var sprintWindow = 7
    var autoJump = false
    var autoJumpRequest = false
    private var sprintTriggerTime = 0
    private var jumpTriggerTime = 0

    init {
        @Suppress("USELESS_CAST")
        (entity.session.profiles as SelectedProfiles?)?.let { profiles ->
            val observed = Collections.newSetFromMap(IdentityHashMap<ControlsProfile, Boolean>()) // a pinned profile can come back
            profiles::controls.observe(this, true) { controls ->
                autoJump = controls.autoJump
                sprintWindow = controls.sprintWindow
                entity.rotateWithMinecart = controls.rotateWithMinecart
                if (!observed.add(controls)) return@observe
                controls::sprintWindow.observe(this) { if (profiles.controls === controls) sprintWindow = it }
                controls::rotateWithMinecart.observe(this) { if (profiles.controls === controls) entity.rotateWithMinecart = it }
            }
        }
    }

    val hasForwardImpulse get() = moveVector.y > 1.0E-5f
    val eyeInWater get() = submersion.eye is WaterFluid
    val inShallowWater get() = inWater && !wasEyeInWater
    internal val isVisuallyCrawling get() = entity.isVisuallySwimming && !submersion.inSwimmable
    val isMovingSlowly: Boolean
        get() {
            val connection = entity.session.connection
            if (!ViaTranslation.slowsBySneakKey(connection)) return crouching || isVisuallyCrawling
            return keys.sneak && (!entity.abilities.flying || ViaTranslation.slowsFlying(connection))
        }

    /** Forward enough for a sprint: on older servers the sneak key leaves too little, also in flight. */
    private val sprintsForward get() = hasForwardImpulse && !(keys.sneak && ViaTranslation.slowsBySneakKey(entity.session.connection))

    override val movesAsSpectator: Boolean get() = entity.isLocalSpectator

    override fun canClimb() = !movesAsSpectator && !entity.abilities.flying

    override fun baseTick() {
        val wasUnderwater = wasEyeInWater
        wasEyeInWater = eyeInWater
        if (wasEyeInWater != wasUnderwater) entity.sounds.underwater(wasEyeInWater)
        super.baseTick()
    }

    override fun tick() {
        if (entity.attachment.vehicle == null) entity.handsBusy = false
        if (movesAsSpectator) entity.setOnGround(false)
        super.tick()
    }

    override fun finishTick() {
        super.finishTick()
        updatePose()
        ticked = true
    }

    /** A rider reports its rotation and vehicle also while the vehicle does not tick. */
    fun sendMovement() {
        if (!ticked && (entity.attachment.vehicle == null || entity.session.load.tracker != null)) return
        val keys = if (ticked) keys else entity.input // an automatic jump lasts only for the tick that makes it
        ticked = false
        sender.tick(keys)
    }

    fun updateSwimming() {
        if (entity.abilities.flying) {
            entity.isSwimming = false
            return
        }
        val vehicle = entity.attachment.vehicle
        entity.isSwimming = when {
            entity.isSwimming -> entity.isSprinting && submersion.inSwimmable && vehicle == null
            else -> entity.isSprinting && submersion.eyeInSwimmable && vehicle == null && submersion.isSwimmable(positionInfo.state)
        }
    }

    fun getAABB(pose: Poses): AABB {
        val dimensions = entity.getDimensions(pose) ?: entity.dimensions
        val halfWidth = dimensions.x / 2.0f
        return AABB(Vec3d(-halfWidth, 0.0f, -halfWidth), Vec3d(halfWidth, dimensions.y, halfWidth))
    }

    /** Older servers let lower passages pass than the player is tall; a jump still ends where the whole player touches the ceiling. */
    override val headroom: Double
        get() = if (inWater || entity.pose != Poses.STANDING || ViaTranslation.playerHeight(entity.session.connection, false) == null) 0.0 else ViaTranslation.OLD_HEADROOM

    fun wouldPoseCollide(pose: Poses): Boolean {
        return !entity.session.world.isSpaceEmpty(entity, (getAABB(pose) + position).shrink(0.0000001), positionInfo.chunk, entities = true)
    }

    fun moveToFreeStandingY() {
        entity.pose = Poses.STANDING
        val world = entity.session.world
        val minY = world.dimension.minY
        val maxY = world.dimension.maxY
        val x = position.x
        var y = position.y
        val z = position.z
        while (y > minY && y <= maxY) {
            forceTeleport(Vec3d(x, y, z))
            val box = aabb
            if (box == null || world.isSpaceEmpty(entity, box, positionInfo.chunk, entities = true)) break
            y += 1.0
        }
    }

    override fun isHolding(): Boolean {
        return !entity.abilities.flying && entity.input.sneak
    }

    override fun shouldAdjustForSneaking(movement: MVec3d): Boolean {
        if (entity.abilities.flying || movement.y > 0.0 || !entity.input.sneak) return false
        return onGround || fallDistance < stepHeight && hasFloor(0.0, 0.0, (stepHeight - fallDistance).toDouble())
    }

    fun wouldCollideAt(position: BlockPosition, predicate: CollisionPredicate? = null): Boolean {
        val aabb = aabb ?: return false
        val offset = AABB(position.x + 0.0, aabb.min.y, position.z + 0.0, position.x + 1.0, aabb.max.y, position.z + 1.0).shrink(1.0E-7)
        return WorldIterator(offset, entity.session.world, positionInfo.chunk).hasCollisions(entity, offset, false, predicate)
    }

    fun canSprint(allowShallow: Boolean): Boolean {
        if (entity.effects[VisionEffect.Blindness] != null) return false
        val vehicle = entity.attachment.vehicle
        if (vehicle != null) {
            if (!vehicle.isLocallyAuthoritative || !vehicle.canSprint) return false
        } else if (entity.healthCondition.hunger <= 6 && !entity.abilities.allowFly) {
            return false
        }
        return allowShallow || entity.abilities.flying || !inShallowWater
    }

    private fun updateSprinting(previous: PlayerMovementInput, wasForward: Boolean) {
        val passenger = entity.attachment.vehicle != null
        val using = entity.using
        val usingForbids = using != null && !ItemData.useEffects(using.stack).canSprint
        if (previous.sneak || usingForbids && !passenger || keys.backward) sprintTriggerTime = 0

        val eyeSwimmable = submersion.eyeInSwimmable
        val canStart = !entity.isSprinting && sprintsForward && canSprint(false) && !usingForbids && (!entity.isFlyingWithElytra || eyeSwimmable) && (!isMovingSlowly || eyeSwimmable)
        if (canStart && !wasForward) {
            if (sprintTriggerTime > 0) entity.isSprinting = true else sprintTriggerTime = sprintWindow
        }
        if (canStart && keys.sprint) entity.isSprinting = true

        if (!entity.isSprinting) return
        val stop = if (entity.isSwimming) {
            !canSprint(true) || !submersion.inSwimmable || !hasForwardImpulse && !onGround && !keys.sneak
        } else {
            !canSprint(false) || !sprintsForward || horizontalCollision && !minorHorizontalCollision
        }
        if (stop) entity.isSprinting = false
    }

    private fun updateFlying(previous: PlayerMovementInput, autoJumped: Boolean): Boolean {
        if (movesAsSpectator) {
            if (!entity.abilities.flying) entity.abilities = entity.abilities.copy(flying = true)
            return false
        }
        var toggled = false
        if (entity.abilities.allowFly && !autoJumped && !previous.jump && keys.jump) {
            if (jumpTriggerTime == 0) {
                jumpTriggerTime = 7
            } else if (!entity.isSwimming && (entity.attachment.vehicle == null || jumpableVehicle != null)) {
                entity.abilities = entity.abilities.copy(flying = !entity.abilities.flying)
                if (entity.abilities.flying && onGround) addJumpVelocity()
                sender.sendFly()
                jumpTriggerTime = 0
                toggled = true
            }
        }
        if (jumpTriggerTime > 0) jumpTriggerTime--
        return toggled
    }

    private fun checkFlying() {
        if (!onGround || !entity.abilities.flying || movesAsSpectator) return
        entity.abilities = entity.abilities.copy(flying = false)
        sender.sendFly()
    }

    private fun computeCrouching(shift: Boolean): Boolean {
        if (entity.abilities.flying || entity.isSwimming || entity.attachment.vehicle != null) return false
        if (wouldPoseCollide(Poses.SNEAKING)) return false
        return shift || !entity.isSleeping && wouldPoseCollide(Poses.STANDING)
    }

    fun modifyInput(raw: Vec2f): Vec2f {
        if (raw.x == 0.0f && raw.y == 0.0f) return raw
        var x = raw.x * 0.98f
        var y = raw.y * 0.98f
        val using = entity.using
        if (using != null && entity.attachment.vehicle == null) {
            val multiplier = ItemData.useEffects(using.stack).speedMultiplier
            x *= multiplier
            y *= multiplier
        }
        if (isMovingSlowly) {
            val speed = entity.attributes[MinecraftAttributes.SNEAKING_SPEED].toFloat()
            x *= speed
            y *= speed
        }
        val length = sqrt(x * x + y * y)
        if (length <= 0.0f) return Vec2f(x, y)
        x /= length
        y /= length
        val ax = abs(x)
        val ay = abs(y)
        val ratio = if (ay > ax) ax / ay else ay / ax
        val corrected = minOf(length * sqrt(1.0f + ratio * ratio), 1.0f)
        return Vec2f(x * corrected, y * corrected)
    }

    private fun readInput() {
        entity.readKeys()?.let { entity.input = it }
        val keys = entity.input
        this.keys = keys
        val forward = impulse(keys.forward, keys.backward)
        val strafe = impulse(keys.left, keys.right)
        val length = sqrt(strafe * strafe + forward * forward)
        moveVector = if (length < 1.0E-4f) Vec2f.EMPTY else Vec2f(strafe / length, forward / length)

        if (entity.session.camera.entity != entity) {
            input.applyAirResistance()
            return
        }
        input.jumping = keys.jump
    }

    /** After the glide start: a glide that starts again in this tick is not slowed. */
    private fun applyInput() {
        if (entity.session.camera.entity != entity) return
        val modified = modifyInput(moveVector)
        input.sideways = modified.x
        input.forwards = modified.y
    }

    private fun updateFlyY() {
        if (!entity.abilities.flying || entity.session.camera.entity != entity) return
        var direction = 0
        if (keys.sneak) direction--
        if (keys.jump) direction++
        if (direction == 0) return
        this.velocity.y += direction * entity.abilities.flyingSpeed * 3.0f
    }

    private fun sink() {
        if (!inWater || !keys.sneak || !canJumpOrSwim) return
        this.velocity.y -= FLUID_GRAVITY
    }

    override fun reset() {
        super.reset()
        waterVisionTime = 0
    }

    override fun tickMovement() {
        waterVisionTime = FogCalculator.tickWaterVision(waterVisionTime, eyeInWater, entity.gamemode == Gamemodes.SPECTATOR)
        updateSwimming()
        if (sprintTriggerTime > 0) sprintTriggerTime--

        val vehicle = entity.attachment.vehicle
        val previous = keys
        val wasForward = hasForwardImpulse
        crouching = computeCrouching(previous.sneak)
        readInput()

        val autoJumped = autoJumpRequest
        if (autoJumped) {
            if (entity.session.camera.entity === entity) input.jumping = true
            keys = keys.copy(jump = true)
            autoJumpRequest = false
        }

        tryPushOutOfBlock()
        updateSprinting(previous, wasForward)

        val toggled = updateFlying(previous, autoJumped)
        tickElytra(previous, toggled, vehicle)
        entity.sounds.wasFallFlying = entity.isFlyingWithElytra
        applyInput()
        sink()
        updateFlyY()

        tickRidingJump(previous)
        super.tickMovement()
        checkFlying()
    }

    override val glides get() = super.glides && !entity.abilities.flying

    override fun getVelocityMultiplier(): Float {
        if (entity.abilities.flying || entity.isFlyingWithElytra) {
            return 1.0f
        }
        return super.getVelocityMultiplier()
    }

    private fun travelSwimming(input: MovementInput) {
        val look = rotation.front.y.toDouble()
        val above = entity.session.world[BlockPosition(position.x.floor.clampX(), (position.y + 0.9).floor.clampY(), position.z.floor.clampZ())]

        if (look <= 0.0 || input.jumping || above?.fluidContent?.empty == false) {
            val speed = if (look < -0.2) 0.085 else 0.06
            this.velocity.y += (look - velocity.y) * speed
        }

        super.travel(input)
    }

    private fun travelFlying(input: MovementInput) {
        val upwards = velocity.y * 0.6
        val previousAirSpeed = this.airSpeed
        this.airSpeed = entity.abilities.flyingSpeed

        if (entity.isSprinting) {
            this.airSpeed *= 2.0f
        }

        super.travel(input)
        this.velocity.y = upwards

        this.airSpeed = previousAirSpeed

        fallDistance = 0.0f
    }

    override fun travel(input: MovementInput) {
        val box = aabb
        when {
            entity.attachment.vehicle != null -> super.travel(input)
            entity.isSwimming -> travelSwimming(input)
            entity.abilities.flying -> travelFlying(input)
            else -> super.travel(input)
        }
        if (entity.autoSpinAttackTicks > 0 && box != null) autoSpinAttack(box)
    }

    /** physics/movement 91: after travel the spin loses a tick, then ends on the first living entity touched or, touching nothing, on a horizontal collision. */
    private fun autoSpinAttack(before: AABB) {
        entity.autoSpinAttackTicks--
        val area = before + (aabb ?: return)
        val touched = entity.session.world.entities.filter { it !== entity && !(it is PlayerEntity && it.gamemode == Gamemodes.SPECTATOR) && it.physics.aabb?.intersects(area) == true }
        val living = touched.firstOrNull { it is LivingEntity } as? LivingEntity
        if (living != null) {
            entity.session.camera.interactions.attack.localAttack(living)
            entity.autoSpinAttackTicks = 0
            velocity *= -0.2
        } else if (touched.isEmpty() && horizontalCollision) {
            entity.autoSpinAttackTicks = 0
        }
    }

    override fun afterMove(movement: Vec3d, collision: Vec3d) {
        updateAutoJump(movement, collision)
    }

    override fun stepped(movement: Vec3d) = entity.sounds.steps.move(movement)

    override fun land(state: BlockState?, distance: Double) = LandingSounds.player(entity, state, distance)

    private fun calculatePose(): Poses {
        val pose = when {
            entity.isSleeping -> Poses.SLEEPING
            entity.isSwimming -> Poses.SWIMMING
            entity.isFlyingWithElytra -> Poses.ELYTRA_FLYING
            entity.isRiptideAttacking -> Poses.SPIN_ATTACK
            keys.sneak && !entity.abilities.flying -> Poses.SNEAKING
            else -> Poses.STANDING
        }

        if (movesAsSpectator || entity.attachment.vehicle != null || !wouldPoseCollide(pose)) {
            return pose
        }

        if (!wouldPoseCollide(Poses.SNEAKING)) {
            return Poses.SNEAKING
        }
        return Poses.SWIMMING
    }

    private fun updatePose() {
        val swims = getAABB(Poses.SWIMMING).max.y <= getAABB(Poses.SNEAKING).max.y // on older servers a swimmer is the taller one
        if (wouldPoseCollide(if (swims) Poses.SWIMMING else Poses.SNEAKING)) return

        val pose = calculatePose()
        if (entity.pose == pose) return
        entity.pose = pose
        aabb = entity.defaultAABB?.let { it + position }
    }

    override fun slowMovement(state: BlockState, multiplier: Vec3d) {
        if (entity.abilities.flying) {
            return
        }
        super.slowMovement(state, multiplier)
    }

    /** The direct vehicle when the player controls it and it can jump now. */
    val jumpableVehicle: PlayerRideableJumping?
        get() = entity.attachment.vehicle?.takeIf { it.primaryPassenger === entity }.nullCast<PlayerRideableJumping>()?.takeIf { it.canJump }
    var jumpRidingScale = 0.0f
        private set
    private var jumpRidingTicks = 0

    /** Inventory key while riding a vehicle with its own inventory screen (physics/vehicles 8). */
    fun openVehicleInventory(): Boolean {
        val vehicle = entity.attachment.vehicle ?: return false
        if (!vehicle.hasCustomInventory) return false
        entity.session.connection.send(EntityActionC2SP(entity.id ?: return false, EntityActionC2SP.EntityActions.OPEN_HORSE_INVENTORY))
        return true
    }

    private fun tickRidingJump(previous: PlayerMovementInput) {
        val vehicle = jumpableVehicle
        if (vehicle == null || vehicle.jumpCooldown > 0) {
            jumpRidingScale = 0.0f
            return
        }
        if (jumpRidingTicks < 0 && ++jumpRidingTicks == 0) jumpRidingScale = 0.0f
        when {
            previous.jump && !keys.jump -> {
                jumpRidingTicks = -10
                val strength = floor(jumpRidingScale * 100.0f).toInt()
                vehicle.onPlayerJump(strength)
                entity.session.connection.send(EntityActionC2SP(entity.id, EntityActionC2SP.EntityActions.START_JUMPING_WITH_HORSE, strength))
            }

            !previous.jump && keys.jump -> {
                jumpRidingTicks = 0
                jumpRidingScale = 0.0f
            }

            previous.jump -> jumpRidingScale = if (++jumpRidingTicks < 10) jumpRidingTicks * 0.1f else 0.8f + 2.0f / (jumpRidingTicks - 9) * 0.1f
        }
    }

    override fun tickRiding() {
        entity.setOnGround(false)
        super.tickRiding()
        entity.handsBusy = false
        val vehicle = entity.attachment.vehicle
        if (vehicle is InputSteerable && vehicle.clientControlled) {
            vehicle.input = entity.input
            entity.handsBusy = entity.input.left || entity.input.right || entity.input.forward || entity.input.backward
        }
    }

    companion object {
        val FLUID_GRAVITY = 0.04f.d

        private fun impulse(positive: Boolean, negative: Boolean) = when {
            positive == negative -> 0.0f
            positive -> 1.0f
            else -> -1.0f
        }
    }
}
