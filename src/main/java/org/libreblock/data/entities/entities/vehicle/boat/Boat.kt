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
package org.libreblock.data.entities.entities.vehicle.boat

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.Animal
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.entities.properties.riding.InputSteerable
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.LinearInterpolator
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.vehicle.boat.BoatPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import kotlin.math.PI
import kotlin.math.sin

open class Boat(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation), InputSteerable {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.88f * dimensions.y, 0.64f * dimensions.x)
    override val quadLeash: QuadLeash get() = QuadLeash.BOAT

    val paddlePhases = FloatArray(2)
    var bubbleMultiplier = 0.0f
        private set
    var bubbleAngle = 0.0f
        private set
    var oldBubbleAngle = 0.0f
        private set

    /** Client ticks in a row the boat was underwater (entity/interaction-results 16). */
    var underwaterTicks = 0

    /** Boat client tick (entity/client-entities 47). */
    override fun tick() {
        if (timeSinceLastHit > 0) data[TIME_SINCE_LAST_HIT_DATA] = timeSinceLastHit - 1
        if (damageTaken > 0.0f) data[DAMAGE_TAKEN_DATA] = damageTaken - 1.0f
        super.tick()
        bubbleMultiplier = (bubbleMultiplier + if (splashTimer > 0) 0.05f else -0.1f).coerceIn(0.0f, 1.0f)
        oldBubbleAngle = bubbleAngle
        bubbleAngle = bubbleAngle(age, bubbleMultiplier)
    }

    /** Events 71 and 72 after the parents (entity/client-entities 52). */
    override fun handleEvent(id: Int): Boolean {
        val handled = super.handleEvent(id)
        if (id != 71 && id != 72) return handled
        if (isSimulated) {
            val velocity = physics.velocity
            if (id == 71) velocity.y += -0.7 else velocity.y = 0.6
        }
        return true
    }

    override fun createInterpolator(): EntityInterpolator = LinearInterpolator(this)

    override var input: PlayerMovementInput = PlayerMovementInput()

    override val primaryPassenger: Entity? get() = attachment.firstPassenger.takeIf { it is PlayerEntity }

    override val canRaycast: Boolean get() = true

    private val raft: Boolean get() = type.identifier.path.endsWith("raft")
    protected open val capacity: Int get() = 2
    protected open val seatOffset: Float get() = 0.0f

    /** entity/interpolation-tracking 38a. */
    override fun passengerAttachment(passenger: Entity): Vec3d {
        val height = if (raft) dimensions.y * 0.8888889f else dimensions.y / 3.0f
        var z = seatOffset
        if (attachment.passengers.size > 1) {
            z = if (attachment.indexOf(passenger) == 0) 0.2f else -0.6f
            if (passenger is Animal) z += 0.2f
        }
        return EntityAttachments.rotate(Vec3d(0.0, height.toDouble(), z.toDouble()), physics.rotation.yaw)
    }

    /** entity/interpolation-tracking 40a, physics/vehicles 42. */
    override fun couple(passenger: Entity) {
        if (canTurn(passenger)) return
        if (passenger.isLocallyAuthoritative) {
            val turn = physics().deltaRotation
            val rotation = passenger.physics.rotation
            passenger.physics.forceSetRotation(EntityRotation(rotation.yaw + turn, rotation.pitch))
            passenger.physics.forceSetHeadYaw(passenger.physics.headYaw + turn)
        }
        clamp(passenger)
    }

    /** Seat clamp of a passenger turning its view; the correction also moves the old yaw (physics/vehicles 42). */
    fun clampView(passenger: Entity) {
        if (canTurn(passenger)) return
        val correction = clamp(passenger)
        val old = passenger.physics.oldRotation
        passenger.physics.oldRotation = EntityRotation(old.yaw + correction, old.pitch)
    }

    private fun canTurn(passenger: Entity) = session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, CAN_TURN, passenger.type)

    private fun clamp(passenger: Entity): Float {
        val yaw = physics.rotation.yaw
        val body = if (passenger is Animal && attachment.passengers.size == capacity) yaw + (if ((passenger.id ?: 0) % 2 == 0) 90.0f else 270.0f) else yaw
        if (passenger is LivingEntity) passenger.rotateBody(body)
        val rotation = passenger.physics.rotation
        if (passenger is Mob) {
            passenger.physics.setRotation(body, rotation.pitch)
            passenger.clampHeadToBody(passenger.maxHeadTurn)
            return 0.0f
        }
        val difference = EntityAngles.wrap(rotation.yaw - body)
        val correction = difference.coerceIn(-MAX_TURN, MAX_TURN) - difference
        passenger.physics.forceSetRotation(EntityRotation(rotation.yaw + correction, rotation.pitch))
        return correction
    }

    override fun createPhysics() = BoatPhysics(this)

    override fun physics(): BoatPhysics = super.physics().unsafeCast()

    override val canBeSolid: Boolean get() = true
    override fun isCollidableWith(other: Entity?) = true

    fun setPaddleState(left: Boolean, right: Boolean) {
        data[PADDLE_LEFT_TURNING_DATA] = left
        data[PADDLE_RIGHT_TURNING_DATA] = right
    }

    @get:SynchronizedEntityData
    var timeSinceLastHit: Int
        get() = data.get(TIME_SINCE_LAST_HIT_DATA, 0)
        set(value) { data[TIME_SINCE_LAST_HIT_DATA] = value }

    @get:SynchronizedEntityData
    var hitDirection: Int
        get() = data.get(HIT_DIRECTION_DATA, 1)
        set(value) { data[HIT_DIRECTION_DATA] = value }

    @get:SynchronizedEntityData
    var damageTaken: Float
        get() = data.get(DAMAGE_TAKEN_DATA, 0.0f)
        set(value) { data[DAMAGE_TAKEN_DATA] = value }

    override fun animateHurt(yaw: Float) {
        hitDirection = -hitDirection
        timeSinceLastHit = 10
        damageTaken *= 11.0f
    }

    @get:SynchronizedEntityData
    val material: BoatMaterials
        get() = BoatMaterials.VALUES.getOrNull(data.get(MATERIAL_DATA, BoatMaterials.OAK.ordinal)) ?: BoatMaterials.OAK

    @get:SynchronizedEntityData
    val isLeftPaddleTurning: Boolean
        get() = data.get(PADDLE_LEFT_TURNING_DATA, false)

    @get:SynchronizedEntityData
    val isRightPaddleTurning: Boolean
        get() = data.get(PADDLE_RIGHT_TURNING_DATA, false)

    @get:SynchronizedEntityData
    val splashTimer: Int
        get() = data.get(SPLASH_TIMER_DATA, 0)

    enum class BoatLocations {
        WATER,
        SUBMERGED,
        SUBMERGED_FLOWING,
        LAND,
        AIR
        ;
    }

    enum class BoatMaterials {
        OAK,
        SPRUCE,
        BIRCH,
        JUNGLE,
        ACACIA,
        DARK_OAK,
        MANGROVE,
        BAMBOO,
        ;

        companion object : ValuesEnum<BoatMaterials> {
            override val VALUES: Array<BoatMaterials> = values()
            override val NAME_MAP: Map<String, BoatMaterials> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<Boat> {
        override val identifier = minecraft("boat")
        const val PADDLE_STEP = (PI / 8.0).toFloat()
        const val MAX_TURN = 105.0f
        private val CAN_TURN = minecraft("can_turn_in_boats")

        /** 10 × sin(0.5 × tick count) × multiplier degrees, with the double-precision sine cast to single precision. */
        fun bubbleAngle(ticks: Int, multiplier: Float) = 10.0f * sin(0.5 * ticks).toFloat() * multiplier
        private val TIME_SINCE_LAST_HIT_DATA = EntityDataField("BOAT_HURT")
        private val HIT_DIRECTION_DATA = EntityDataField("BOAT_HURT_DIRECTION")
        private val DAMAGE_TAKEN_DATA = EntityDataField("BOAT_DAMAGE_TAKEN")
        private val MATERIAL_DATA = EntityDataField("BOAT_MATERIAL")
        val PADDLE_LEFT_TURNING_DATA = EntityDataField("BOAT_PADDLE_LEFT")
        val PADDLE_RIGHT_TURNING_DATA = EntityDataField("BOAT_PADDLE_RIGHT")
        val SPLASH_TIMER_DATA = EntityDataField("BOAT_BUBBLE_TIME")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Boat {
            return Boat(session, entityType, data, position, rotation)
        }
    }
}
