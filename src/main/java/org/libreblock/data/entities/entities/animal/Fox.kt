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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityEffects.itemData
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemBehaviorHelpers
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.min

class Fox(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.55f * eyeHeight, 0.4f * dimensions.x)

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            45 -> {
                val stack = equipment[EquipmentSlots.MAIN_HAND] ?: return true
                val data = itemData(stack)
                val position = physics.position
                val pitch = physics.rotation.pitch
                val yaw = physics.rotation.yaw
                val look = ItemBehaviorHelpers.viewVector(pitch, yaw)
                repeat(8) {
                    var velocity = Vec3d((random.nextFloat() - 0.5) * 0.1, random.nextFloat() * 0.1 + 0.1, 0.0)
                    velocity = EntityAngles.rotateItemParticle(velocity, pitch, yaw)
                    particle(EntityEffects.ITEM, Vec3d(position.x + look.x / 2.0, position.y, position.z + look.z / 2.0), velocity.plus(y = 0.05), data)
                }
            }

            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val variant: FoxVariants
        get() = FoxVariants.VALUES.getOrNull(data.get(VARIANT_DATA, FoxVariants.RED.ordinal)) ?: FoxVariants.RED

    private fun getFoxFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isSitting: Boolean
        get() = getFoxFlag(0x01)

    @get:SynchronizedEntityData
    val isCrouching: Boolean
        get() = getFoxFlag(0x04)

    @get:SynchronizedEntityData
    val isInterested: Boolean
        get() = getFoxFlag(0x08)

    @get:SynchronizedEntityData
    val isPouncing: Boolean
        get() = getFoxFlag(0x10)

    @get:SynchronizedEntityData
    override val isSleeping: Boolean
        get() = getFoxFlag(0x20)

    @get:SynchronizedEntityData
    val isFaceplanted: Boolean
        get() = getFoxFlag(0x40)

    @get:SynchronizedEntityData
    val isDefending: Boolean
        get() = getFoxFlag(0x80)

    @get:SynchronizedEntityData
    val owner: UUID?
        get() = data.get(OWNER_DATA, null)

    @get:SynchronizedEntityData
    val trusted: UUID?
        get() = data.get(TRUSTED_DATA, null)


    enum class FoxVariants {
        RED,
        SNOW,
        ;

        companion object : ValuesEnum<FoxVariants> {
            override val VALUES: Array<FoxVariants> = values()
            override val NAME_MAP: Map<String, FoxVariants> = EnumUtil.getEnumValues(VALUES)
        }
    }

    var interested = 0.0f
        private set
    var oldInterested = 0.0f
        private set
    var crouch = 0.0f
        private set
    var oldCrouch = 0.0f
        private set

    fun headRoll(partial: Float) = EntityAngles.lerp(partial, oldInterested, interested) * 0.11f * VanillaMath.PI

    /** Fox movement step (entity/mob-client-ticks 41). */
    override fun movementStep() {
        if (isSleeping || isDeadOrDying) physics().input.let {
            it.jumping = false
            it.sideways = 0.0f
            it.forwards = 0.0f
        }
        super.movementStep()
        if (isDefending && random.nextFloat() < 0.05f) entitySound(AGGRO, 1.0f, (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f)
    }

    /** Fox client tick (entity/mob-client-ticks 41). */
    override fun tick() {
        super.tick()
        oldInterested = interested
        interested += ((if (isInterested) 1.0f else 0.0f) - interested) * 0.4f
        oldCrouch = crouch
        crouch = if (isCrouching) min(5.0f, crouch + 0.2f) else 0.0f
    }

    companion object : EntityFactory<Fox> {
        override val identifier = minecraft("fox")
        private val AGGRO = minecraft("entity.fox.aggro")
        private val VARIANT_DATA = EntityDataField("FOX_VARIANT")
        private val FLAGS_DATA = EntityDataField("FOX_FLAGS")
        private val OWNER_DATA = EntityDataField("FOX_TRUSTED_1")
        private val TRUSTED_DATA = EntityDataField("FOX_TRUSTED_2")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Fox {
            return Fox(session, entityType, data, position, rotation)
        }
    }
}
