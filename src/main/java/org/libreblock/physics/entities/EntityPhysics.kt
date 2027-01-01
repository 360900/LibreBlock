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

package org.libreblock.physics.entities

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.primitive.DoubleUtil
import de.bixilon.kutil.primitive.DoubleUtil.matches
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.types.building.FenceBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.boss.wither.WitherBoss
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.entities.entities.monster.Frostbite
import org.libreblock.data.entities.entities.monster.Spider
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.ShulkerBullet
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.world.audio.StepSounds
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.handler.entity.StepHandler
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.PixLyzerBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.snow.PowderSnowBlock
import org.libreblock.data.registries.blocks.types.pvp.CobwebBlock
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.shapes.aabb.AABBIterator
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.entities.EntityGrid
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.physics.EntityPositionInfo
import org.libreblock.physics.handlers.general.AbstractEntityPhysics
import org.libreblock.physics.handlers.movement.SneakAdjuster
import org.libreblock.physics.handlers.movement.StepAdjuster
import org.libreblock.physics.parts.CollisionMovementPhysics.collide
import org.libreblock.physics.parts.InsideBlocksPhysics
import org.libreblock.physics.parts.InsideBlocksPhysics.applyPushedInsideBlocks
import org.libreblock.physics.submersion.SubmersionState
import org.libreblock.physics.PhysicsConstants
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.living.LivingEntityPhysics
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt

open class EntityPhysics<E : Entity>(val entity: E) : BasicPhysicsEntity(), AbstractEntityPhysics, StepAdjuster {
    override val _entity: Entity get() = entity
    val submersion = SubmersionState(this)

    var rotation = EntityRotation.EMPTY
        protected set
    var headYaw = 0.0f
        protected set
    override var positionInfo = EntityPositionInfo.EMPTY
        protected set


    override var aabb = entity.defaultAABB
        protected set(value) {
            field = value
            gridSlot?.update(value)
        }

    /** Set while the entity is in a world. */
    @Volatile
    internal var gridSlot: EntityGrid.Slot? = null
    open var onGround = false

    open var fallDistance = 0.0f

    open val fluidPushable get() = true
    open val isSwimming: Boolean get() = entity.isSwimming
    open val canJumpOrSwim: Boolean get() = true
    open val inWater: Boolean get() = submersion[WaterFluid] > 0.0

    override val stepHeight get() = 0.0f

    /** What is kept free above the head when rising. */
    open val headroom: Double get() = 0.0

    open val eyeHeight: Float get() = entity.eyeHeight
    open val eyeY get() = position.y + eyeHeight

    var horizontalCollision: Boolean = false
    var movementMultiplier: Vec3d = Vec3d.EMPTY
        private set


    var oldPosition = Vec3d.EMPTY
        private set

    /** The position of the common tick step, which the tick-count-0 overwrite of [oldPosition] leaves (rendering/entity-light-shadows A3). */
    var tickOldPosition = Vec3d.EMPTY
    private var previousRotation = EntityRotation.EMPTY

    /** Non-finite components are ignored, as for [rotation]. */
    var oldRotation: EntityRotation
        get() = previousRotation
        set(value) {
            previousRotation = value.finiteOr(previousRotation)
        }

    /** A mouse turn moves the previous rotation without the non-finite guard. */
    fun turnOldRotation(rotation: EntityRotation) {
        previousRotation = rotation
    }

    /** Non-finite components are ignored and keep the current ones. */
    open fun forceSetRotation(rotation: EntityRotation) {
        this.rotation = rotation.finiteOr(this.rotation)
    }

    /** Stores a rotation: non-finite values are ignored, yaw is reduced by remainder 360 and pitch clamped (entity/client-entities 4 and 5). */
    fun setRotation(yaw: Float, pitch: Float) {
        val yaw = if (yaw.isFinite()) yaw % 360.0f else rotation.yaw
        val pitch = if (pitch.isFinite()) (pitch % 360.0f).coerceIn(-90.0f, 90.0f) else rotation.pitch
        forceSetRotation(EntityRotation(yaw, pitch))
    }

    fun storeOld() {
        oldPosition = position
        tickOldPosition = position
        oldRotation = rotation
    }

    open fun resetOld() = storeOld()

    /** Takes the values unchecked, non-finite ones too. */
    fun setOld(position: Vec3d, rotation: EntityRotation) {
        oldPosition = position
        tickOldPosition = position
        previousRotation = rotation
    }

    fun resetOldPosition() {
        oldPosition = position
    }

    fun resetOldRotation() {
        oldRotation = rotation
    }

    /** Teleports and sets the previous-tick position too. */
    fun snap(position: Vec3d) {
        forceTeleport(position)
        oldPosition = position
        tickOldPosition = position
    }

    fun rebaseOld() {
        oldRotation = EntityRotation(EntityAngles.rebase(rotation.yaw, oldRotation.yaw), EntityAngles.rebase(rotation.pitch, oldRotation.pitch))
    }

    open fun forceSetHeadYaw(headYaw: Float) {
        this.headYaw = headYaw
    }

    override fun forceTeleport(position: Vec3d) {
        super.forceTeleport(position)
        aabb = entity.defaultAABB?.let { it + position }
        updatePositionInfo()
    }

    private fun updatePositionInfo() {
        positionInfo = EntityPositionInfo.of(this, this.positionInfo)
    }

    internal fun replaceChunk(old: Chunk, replacement: Chunk) {
        if (positionInfo.chunk !== old || old.position != replacement.position) return
        positionInfo = EntityPositionInfo.of(this, EntityPositionInfo.EMPTY)
    }

    override fun preTick() {
        super.preTick()
        updatePositionInfo() // TODO: this kills performance, it is not needed most if the times. Only if the world changes
    }

    var walkDistance = 0.0f
        private set
    var walkDistance0 = 0.0f
        private set

    var inPowderSnow = false
    var wasInPowderSnow = false
        private set

    override fun tick() {
        baseTick()
    }

    /** Per-tick resets, the sprint emitter and the fluid update. */
    open fun baseTick() {
        walkDistance0 = walkDistance
        if (deferInsideBlocks) {
            moves.clear()
            tickStart = position
            wasInPowderSnow = inPowderSnow
            inPowderSnow = false
        }
        // The minecart tick updates fluids without a base tick; displays, markers and the like skip the fluid scan.
        if (entity.hasBaseTick || entity is AbstractMinecart) tickFluids()
    }

    /** First-tick state: no water splash while set (entity/mob-tick-gaps 6). */
    var firstTick = true

    /** Sprint emitter (base tick only) and fluid update, which ends the first tick. */
    fun tickFluids() {
        if (entity.hasBaseTick) sprintParticles()
        submersion.tick()
        firstTick = false
    }

    /** The sprint emitter of the base tick, before the fluid update (entity/mob-tick-gaps 1). */
    fun sprintParticles() {
        if (entity.canSprintParticle()) entity.sprintParticles()
    }

    open fun reset() {
        this.velocity.clear()
    }

    var supportingBlock: BlockPosition? = null
        private set
    private var groundWithoutBlock = false

    fun getLandingPosition() = getOnPosition(FALL_OFFSET)

    fun getOnPosition(offset: Float): BlockPosition {
        val position = this.position
        val y = (position.y - offset).floor.clampY()
        val supporting = supportingBlock ?: return BlockPosition(position.x.floor.clampX(), y, position.z.floor.clampZ())
        if (offset <= SUPPORT_OFFSET) return supporting
        val state = entity.session.world[supporting]
        if ((offset <= 0.5f && (state?.block is FenceBlock || state?.stateFlags?.rule == StateFlags.Rule.FENCE)) || state.isIn(entity.session.tags, WALLS) || state.isIn(entity.session.tags, FENCE_GATES)) return supporting
        return BlockPosition(supporting.x, y, supporting.z)
    }

    fun getOnState(offset: Float) = entity.session.world[getOnPosition(offset)]

    private fun findSupportingBlock(area: AABB): BlockPosition? {
        val world = entity.session.world
        val iterator = AABBIterator(BlockPosition(((area.min.x - 1.0E-7).floor - 1).clampX(), ((area.min.y - 1.0E-7).floor - 1).clampY(), ((area.min.z - 1.0E-7).floor - 1).clampZ()), BlockPosition(((area.max.x + 1.0E-7).floor + 1).clampX(), ((area.max.y + 1.0E-7).floor + 1).clampY(), ((area.max.z + 1.0E-7).floor + 1).clampZ()))
        val context = EntityCollisionContext(entity, this, area)
        var best: BlockPosition? = null
        var distance = Double.MAX_VALUE
        WorldIterator(iterator, world, positionInfo.chunk).forEachCollision(context) { position, shape ->
            if (!shape.intersects(area, -position)) return@forEachCollision
            val dx = position.x + 0.5 - this.position.x
            val dy = position.y + 0.5 - this.position.y
            val dz = position.z + 0.5 - this.position.z
            val current = dx * dx + dy * dy + dz * dz
            if (current > distance) return@forEachCollision
            if (current == distance) {
                val previous = best!!
                if (position.y < previous.y || position.y == previous.y && (position.z < previous.z || position.z == previous.z && position.x < previous.x)) return@forEachCollision
            }
            distance = current
            best = position
        }
        return best
    }

    fun updateSupportingBlock(onGround: Boolean, movement: Vec3d?) {
        val aabb = this.aabb
        if (!onGround || aabb == null) {
            supportingBlock = null
            groundWithoutBlock = false
            return
        }
        val area = AABB(aabb.min.x, aabb.min.y - 1.0E-6, aabb.min.z, aabb.max.x, aabb.min.y, aabb.max.z)
        var found = findSupportingBlock(area)
        if (found != null || groundWithoutBlock) {
            supportingBlock = found
        } else if (movement != null) {
            found = findSupportingBlock(area.offset(Vec3d(-movement.x, 0.0, -movement.z)))
            supportingBlock = found
        }
        groundWithoutBlock = found == null
    }

    open fun getVelocityMultiplier(): Float {
        val info = this.positionInfo
        var state = info.state

        if (state != null && BlockStateFlags.VELOCITY in state.flags) {
            val multiplier = state.block.velocity

            if (multiplier != 1.0f || state.block !is PixLyzerBlock) {
                return multiplier
            }
        }
        state = info.velocityState ?: return 1.0f
        if (BlockStateFlags.VELOCITY in state.flags) {
            return state.block.velocity
        }

        return 1.0f
    }

    /** Speed factor of the block at the feet, else of the one [offset] below. */
    protected fun blockSpeedFactor(offset: Float): Float {
        val feet = positionInfo.state
        val factor = feet?.block?.velocity ?: 1.0f
        if (factor != 1.0f || feet?.block is BubbleColumnBlock || feet?.block.let { it is FluidBlock && it.fluid is WaterFluid }) return factor
        return getOnState(offset)?.block?.velocity ?: 1.0f
    }

    /** Block speed factor at the end of a piston push. */
    protected open fun pushedSpeedFactor(): Float = blockSpeedFactor(FRICTION_OFFSET)

    private fun applyMovementMultiplier(movement: MVec3d, pushed: Boolean) {
        val multiplier = this.movementMultiplier
        if (multiplier.length2() <= 1.0E-7) return

        this.movementMultiplier = Vec3d.EMPTY
        this.velocity.clear()

        if (!pushed) movement *= multiplier
    }

    private fun updateCollision(movement: Vec3d, collision: Vec3d) {
        val collidedX = !movement.x.matches(collision.x, DoubleUtil.DEFAULT_MARGIN)
        val collidedY = !movement.y.matches(collision.y, DoubleUtil.DEFAULT_MARGIN)
        val collidedZ = !movement.z.matches(collision.z, DoubleUtil.DEFAULT_MARGIN)
        this.horizontalCollision = collidedX || collidedZ
        this.verticalCollision = collidedY

        this.onGround = collidedY && movement.y < 0.0
        updateSupportingBlock(onGround, collision)

        if (this.horizontalCollision) {
            if (collidedX) this.velocity.x = 0.0
            if (collidedZ) this.velocity.z = 0.0
        }
    }

    open val deferInsideBlocks: Boolean get() = false

    /** Whether the fluid update is the local player's (physics/movement 39a and 49). */
    open val localFluids: Boolean get() = deferInsideBlocks

    var verticalCollision = false
        protected set
    var minorHorizontalCollision = false
        protected set
    val moves: MutableList<Pair<Vec3d, Vec3d>> = ArrayList(2)
    var tickStart = Vec3d.EMPTY

    open fun afterMove(movement: Vec3d, collision: Vec3d) = Unit

    private val controlledSteps by lazy { StepSounds(entity, { this }) { entity.session.world.soundSeeds.nextLong() } }

    /** Step check of a move with its resolved [movement], after the collision response and before the block speed factor (sound/step-fall 3). */
    open fun stepped(movement: Vec3d) {
        if (entity !is LocalPlayerEntity && entity.clientControlled) controlledSteps.move(movement)
    }

    /** Landing handler of the fall-effects block [state] with the fall [distance] (sound/step-fall 14). */
    open fun land(state: BlockState?, distance: Double) = Unit

    private var pistonTick = Long.MIN_VALUE
    private val pistonMoved = DoubleArray(3)

    /** Movement direction of the moving piston moving this entity, set for the duration of that one move (block/shapes R5). */
    var pistonDirection: Directions? = null
        private set

    /** A piston push by a moving piston going [direction]: limited to 0.51 per axis per game tick, ending early when nothing is left (physics/movement 111, sound/step-fall 3). */
    fun pistonMove(movement: Vec3d, direction: Directions? = null) {
        if (entity.noPhysics) return pistonStep(direction, movement)
        if (movement.x.toRawBits() == 0L && movement.y.toRawBits() == 0L && movement.z.toRawBits() == 0L) return
        if (movement.length2() <= 1.0E-7) return pistonStep(direction, movement)
        val age = entity.session.world.time.age
        if (age != pistonTick) {
            pistonTick = age
            pistonMoved.fill(0.0)
        }
        val axis = if (movement.x != 0.0) 0 else if (movement.y != 0.0) 1 else 2
        val requested = if (axis == 0) movement.x else if (axis == 1) movement.y else movement.z
        val left = (pistonMoved[axis] + requested).coerceIn(-PISTON_LIMIT, PISTON_LIMIT) - pistonMoved[axis]
        pistonMoved[axis] += left
        if (abs(left) <= PISTON_EPSILON) return pushEffects(position)
        pistonStep(direction, Vec3d(if (axis == 0) left else 0.0, if (axis == 1) left else 0.0, if (axis == 2) left else 0.0))
    }

    protected open fun pistonStep(direction: Directions?, movement: Vec3d) {
        val previous = pistonDirection
        pistonDirection = direction
        try {
            move(movement, pushed = true)
        } finally {
            pistonDirection = previous
        }
    }

    open fun getHorizontalRestitution(): Double = 0.0
    open fun getRestitution(state: BlockState?, landing: Boolean, before: Double): Double {
        if (!landing || state == null || -before <= getGravity(before) || entity.isSneaking || state.isIn(entity.session.tags, SUPPRESSES_BOUNCE)) return 0.0
        return (state.block.base.bounce * OBJECT_RESTITUTION).toDouble()
    }

    /** Vertical response to a move blocked after [moved], which was [landing] on the fall-effects block. */
    private fun bounce(landing: Boolean, moved: Double) {
        val before = velocity.y
        val state = getOnState(FALL_OFFSET)
        val restitution = getRestitution(state, landing, before)
        velocity.y = if (restitution == 0.0 || before == 0.0) 0.0 else {
            val progress = moved / before
            val drag = 1.0 + progress * (getVerticalDrag() - 1.0)
            (progress * getGravity(before) - before) * drag * restitution
        }
        if (velocity.y != 0.0 && landing && state?.block?.identifier == SHELF_MUSHROOM && entity !is ItemEntity && entity !is PrimedTNT) entity.session.world.soundSeeds.nextLong()
    }

    private fun isMinorCollision(collision: Vec3d): Boolean {
        val input = (this as? LivingEntityPhysics<*>)?.input ?: return false
        val sin = VanillaMath.sin(rotation.yaw * VanillaMath.DEGREES_TO_RADIANS).toDouble()
        val cos = VanillaMath.cos(rotation.yaw * VanillaMath.DEGREES_TO_RADIANS).toDouble()
        val s = input.sideways.toDouble()
        val f = input.forwards.toDouble()
        val x = s * cos - f * sin
        val z = f * cos + s * sin
        val intended = x * x + z * z
        val actual = collision.x * collision.x + collision.z * collision.z
        if (intended < MINOR_EPSILON || actual < MINOR_EPSILON) return false
        val dot = (x * collision.x + z * collision.z) / sqrt(intended * actual)
        return acos(dot) < MINOR_ANGLE
    }

    private fun moveDeferred(requested: Vec3d, collision: Vec3d, pushed: Boolean) {
        val collidedX = abs(requested.x - collision.x) >= COLLISION_EPSILON
        val collidedZ = abs(requested.z - collision.z) >= COLLISION_EPSILON
        horizontalCollision = collidedX || collidedZ
        verticalCollision = requested.y != collision.y
        onGround = verticalCollision && requested.y < 0.0
        minorHorizontalCollision = horizontalCollision && isMinorCollision(collision)
        updateSupportingBlock(onGround, collision)

        val responds = !pushed || entity.isSimulated
        if (horizontalCollision && responds) {
            val restitution = getHorizontalRestitution()
            if (collidedX) velocity.x = if (restitution == 0.0) 0.0 else -velocity.x * restitution
            if (collidedZ) velocity.z = if (restitution == 0.0) 0.0 else -velocity.z * restitution
        }
        if (verticalCollision && responds) bounce(requested.y < 0.0, collision.y)
        stepped(collision)
        applyVelocityMultiplier(if (pushed) pushedSpeedFactor() else getVelocityMultiplier())
        afterMove(requested, collision)
    }

    open fun getGravity(vertical: Double) = 0.0
    open fun getVerticalDrag() = PhysicsConstants.AIR_RESISTANCEf.toDouble()

    /** Inside effects of a push that started at [start]; no fluid update runs. */
    private fun pushEffects(start: Vec3d) {
        moveEndEffects()
        applyPushedInsideBlocks(start)
    }

    open fun move(movement: Vec3d = this.velocity.unsafe, pushed: Boolean = false) {
        if (pushed && entity.noPhysics) {
            val start = position
            forceTeleport(start + movement)
            entity.interpolator?.predict(position - start)
            if (entity is ShulkerBullet) applyPushedInsideBlocks(start)
            return
        }
        val adjusted = MVec3d(movement)

        applyMovementMultiplier(adjusted, pushed)

        if (this is SneakAdjuster && !pushed) {
            adjustMovementForSneaking(adjusted)
        }
        val collisionMovement = if (entity.noPhysics) adjusted else collide(adjusted.unsafe)
        // TODO: prevent moving into unloaded chunks

        val length2 = collisionMovement.length2()
        val start = position
        if (length2 > 1.0E-7 || adjusted.length2() - length2 < 1.0E-7) {
            forceTeleport(position + collisionMovement.unsafe)
            if (pushed || entity.simulatedEverywhere) entity.interpolator?.predict(position - start)
            if (deferInsideBlocks && !pushed) moves += start to position
        }
        if (entity is LocalPlayerEntity && entity.attachment.vehicle == null) {
            val moved = position.x - start.x + position.z - start.z
            walkDistance += if (moved.isFinite()) collisionMovement.xz.length().toFloat() * 0.6f else Float.NaN
        }
        if (deferInsideBlocks || pushed) {
            moveDeferred(adjusted.unsafe, collisionMovement.unsafe, pushed)
            if (pushed) pushEffects(start)
            return
        }

        updateCollision(adjusted.unsafe, collisionMovement.unsafe)

        if (selfMovePass) {
            if (verticalCollision) bounce(adjusted.y < 0.0, collisionMovement.y)
            moveEndEffects()
            applyPushedInsideBlocks(start)
        } else {
            val position = getLandingPosition()
            val state = entity.session.world[position]
            fall(collisionMovement.y, onGround, state, position)
            if (verticalCollision) {
                bounce(adjusted.y < 0.0, collisionMovement.y)
                if (onGround && state != null && state.block is StepHandler && !entity.isSneaking) state.block.onEntityStep(entity, this, position, state)
            }
            checkBlockCollisions()
        }

        applyVelocityMultiplier()
    }

    /** Whether every self move of this entity runs the movement-aware inside-block pass with its own fall update, before the caller's drag. */
    protected open val selfMovePass: Boolean get() = false

    /** Block effects of a move that runs the inside-block pass, before that pass. */
    protected open fun moveEndEffects() = Unit

    private fun applyVelocityMultiplier(multiplier: Float = getVelocityMultiplier()) {
        if (multiplier == 1.0f) return

        this.velocity.x *= multiplier
        this.velocity.z *= multiplier
    }

    open fun slowMovement(state: BlockState, multiplier: Vec3d) {
        fallDistance = 0.0f
        if (entity is WitherBoss || entity is Spider && state.block is CobwebBlock || entity is Frostbite && state.block is PowderSnowBlock) return
        this.movementMultiplier = multiplier
    }

    fun checkBlockCollisions() {
        if (deferInsideBlocks) return
        val aabb = this.aabb ?: return
        val burning = InsideBlocksPhysics.BurningStep(entity)
        for ((position, state) in WorldIterator(aabb.innerPositions(AABBIterator.IterationOrder.NATURAL), entity.session.world, positionInfo.chunk)) {
            burning.visit(state, position, aabb)
            val block = state.block
            if (block !is EntityCollisionHandler) continue // TODO (performance): cache with block state flags
            block.onEntityCollision(entity, this, position, state)
        }
        burning.apply()
        InsideBlocksPhysics.BurningStep.rain(entity)
    }

    open fun tickRiding() {
        this.velocity.clear()
        entity.forceTick()
        val vehicle = entity.attachment.vehicle ?: return

        vehicle.physics.updatePassengerPosition(this)
        @Suppress("SENSELESS_COMPARISON")
        if (entity.renderInfo != null) entity.renderInfo.sync()
    }

    open fun fall(movement: Double, onGround: Boolean, state: BlockState?, landingPosition: BlockPosition) {
        if (onGround) {
            if (fallDistance > 0.0f) land(state, fallDistance.toDouble())
            this.fallDistance = 0.0f
        } else {
            this.fallDistance -= movement.toFloat()
        }
    }

    open fun updatePassengerPosition(passenger: EntityPhysics<*>) = entity.positionPassenger(passenger.entity)

    companion object {
        const val FRICTION_OFFSET = 0.500001f
        const val SUPPORT_OFFSET = 1.0E-5f
        const val FALL_OFFSET = 0.2f
        internal val SUPPRESSES_BOUNCE = minecraft("suppresses_bounce")
        private val WALLS = minecraft("walls")
        private val FENCE_GATES = minecraft("fence_gates")
        private val SHELF_MUSHROOM = minecraft("shelf_mushroom")
        private const val COLLISION_EPSILON = 1.0E-5f.toDouble()
        private const val MINOR_EPSILON = 1.0E-5f.toDouble()
        private const val MINOR_ANGLE = 0.13962634f.toDouble()
        private const val OBJECT_RESTITUTION = 0.8f
        private const val PISTON_LIMIT = 0.51
        private const val PISTON_EPSILON = 1.0E-5f.toDouble()
    }
}
