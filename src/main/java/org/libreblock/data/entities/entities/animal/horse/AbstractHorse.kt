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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.spread
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.Animal
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.properties.riding.PlayerRideableJumping
import org.libreblock.data.entities.entities.properties.riding.Saddleable
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.physics.entities.vehicle.horse.AbstractHorsePhysics
import org.libreblock.physics.entities.vehicle.horse.GenericHorsePhysics
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

abstract class AbstractHorse(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation), Saddleable, PlayerRideableJumping {
    override val ambientSoundInterval: Int get() = 400
    override val quadLeash: QuadLeash? get() = QuadLeash.DONKEY
    override val hasCustomInventory: Boolean get() = true

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            6 -> spread(EntityEffects.SMOKE, 7, 0.5)
            7 -> spread(EntityEffects.HEART, 7, 0.5)
            else -> return super.handleEvent(id)
        }
        return true
    }

    override val primaryPassenger: LivingEntity? get() = if (isSaddled) attachment.firstPassenger.nullCast<PlayerEntity>() else null

    open val rears: Boolean get() = true

    /** entity/interpolation-tracking 38c. */
    override fun passengerAttachment(passenger: Entity): Vec3d {
        val base = super.passengerAttachment(passenger)
        if (!rears) return base
        val stand = oldStand.toDouble()
        val scale = attachmentScale.toDouble()
        return base + EntityAttachments.rotate(Vec3d(0.0, 0.15 * stand * scale, -0.7 * stand * scale), physics.rotation.yaw)
    }

    /** entity/interpolation-tracking 40c. */
    override fun onPassengerMount(passenger: Entity) {
        passenger.physics.setRotation(oldHeadYaw, physics.oldRotation.pitch)
        passenger.physics.resetOldRotation()
    }

    override fun couple(passenger: Entity) {
        if (passenger is LivingEntity) passenger.bodyYaw = bodyYaw
    }

    private fun getAbstractHorseFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    private fun setAbstractHorseFlag(bitMask: Int, value: Boolean) {
        val current: Byte = data.get(FLAGS_DATA, 0x00)
        val next = if (value) (current.toInt() or bitMask).toByte() else (current.toInt() and bitMask.inv()).toByte()
        data[FLAGS_DATA] = next
    }

    @get:SynchronizedEntityData
    open val isTame: Boolean
        get() = getAbstractHorseFlag(0x02)

    override val isSaddled: Boolean
        get() = VehicleEquipment.hasValidSaddle(this)

    @get:SynchronizedEntityData
    val hasBred: Boolean
        get() = getAbstractHorseFlag(0x08)

    @get:SynchronizedEntityData
    var isEating: Boolean
        get() = getAbstractHorseFlag(0x10)
        set(value) = setAbstractHorseFlag(0x10, value)

    @get:SynchronizedEntityData
    var isRearing: Boolean
        get() = getAbstractHorseFlag(0x20)
        set(value) = setAbstractHorseFlag(0x20, value)

    @get:SynchronizedEntityData
    val isMouthOpen: Boolean
        get() = getAbstractHorseFlag(0x40)

    @get:SynchronizedEntityData
    val owner: UUID?
        get() = data.get(OWNER_DATA, null)

    override val canJump: Boolean get() = isSaddled

    override fun onPlayerJump(strength: Int) = physics().onPlayerJump(strength)

    override fun createPhysics(): AbstractHorsePhysics<*> = GenericHorsePhysics(this)

    override fun physics(): AbstractHorsePhysics<*> = super.physics().unsafeCast()

    var mouthCounter = 0
    var standCounter = 0
    var tailCounter = 0
        private set
    var eat = 0.0f
        private set
    var oldEat = 0.0f
        private set
    var stand = 0.0f
    var oldStand = 0.0f
    var mouth = 0.0f
        private set
    var oldMouth = 0.0f
        private set

    private fun clearFlag(mask: Int) {
        data[FLAGS_DATA] = (data.get(FLAGS_DATA, 0x00.toByte()).toInt() and mask.inv()).toByte()
    }

    /** Whether the local player's empty-handed interaction reaches the riding step (entity/mob-tick-gaps 17). */
    open fun reachesRidingStep(player: PlayerEntity) = isAlive && attachment.passengers.isEmpty() && !isBaby && !(isTame && player.isSneaking)

    /** The riding step clears eating and rearing and the rearing counter; the server mounts the player (entity/mob-tick-gaps 17). */
    fun resetRearing() {
        clearFlag(0x30)
        standCounter = 0
    }

    /** Horse movement step (entity/mob-client-ticks 44). */
    override fun movementStep() {
        if (random.nextInt(200) == 0) tailCounter = 1
        super.movementStep()
    }

    /** Horse client tick (entity/mob-client-ticks 44). */
    override fun tick() {
        super.tick()
        if (mouthCounter > 0 && ++mouthCounter > 30) {
            mouthCounter = 0
            clearFlag(0x40)
        }
        if (standCounter > 0 && --standCounter <= 0) clearFlag(0x20)
        if (tailCounter > 0 && ++tailCounter > 8) tailCounter = 0
        oldEat = eat
        eat = (eat + if (isEating) (1.0f - eat) * 0.4f + 0.05f else -eat * 0.4f - 0.05f).coerceIn(0.0f, 1.0f)
        oldStand = stand
        if (isRearing) {
            eat = 0.0f
            oldEat = 0.0f
            stand += (1.0f - stand) * 0.4f + 0.05f
        } else {
            stand += (0.8f * stand * stand * stand - stand) * 0.6f - 0.05f
        }
        stand = stand.coerceIn(0.0f, 1.0f)
        oldMouth = mouth
        mouth = (mouth + if (isMouthOpen) (1.0f - mouth) * 0.7f + 0.05f else -mouth * 0.7f - 0.05f).coerceIn(0.0f, 1.0f)
    }

    companion object {
        val FLAGS_DATA = EntityDataField("ABSTRACT_HORSE_FLAGS")
        private val OWNER_DATA = EntityDataField("ABSTRACT_HORSE_OWNER_UUID")
    }
}
