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
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.spread
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.PathfinderMob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Allay(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : PathfinderMob(session, entityType, data, position, rotation) {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.6f * eyeHeight, 0.1f * dimensions.x)

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            18 -> spread(EntityEffects.HEART, 3, 0.5)
            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val isDancing: Boolean
        get() = data.getBoolean(IS_DANCING_DATA, false)

    @get:SynchronizedEntityData
    var canDuplicate: Boolean
        get() = data.getBoolean(CAN_DUPLICATE_DATA, true)
        set(value) {
            data[CAN_DUPLICATE_DATA] = value
        }

    var holdTicks = 0.0f
        private set
    var oldHoldTicks = 0.0f
        private set
    var danceTicks = 0
        private set
    var spinTicks = 0.0f
        private set
    var oldSpinTicks = 0.0f
        private set
    val isSpinning: Boolean get() = danceTicks % 55 < 15

    fun holding(partial: Float) = EntityAngles.lerp(partial, oldHoldTicks, holdTicks) / 5.0f
    fun spinning(partial: Float) = EntityAngles.lerp(partial, oldSpinTicks, spinTicks) / 15.0f

    /** Allay client tick (entity/mob-client-ticks 27). */
    override fun tick() {
        super.tick()
        oldHoldTicks = holdTicks
        holdTicks = (holdTicks + if (equipment[EquipmentSlots.MAIN_HAND] != null) 1.0f else -1.0f).coerceIn(0.0f, 5.0f)
        if (!isDancing) {
            danceTicks = 0
            spinTicks = 0.0f
            oldSpinTicks = 0.0f
            return
        }
        danceTicks++
        oldSpinTicks = spinTicks
        spinTicks = (spinTicks + if (isSpinning) 1.0f else -1.0f).coerceIn(0.0f, 15.0f)
    }

    companion object : EntityFactory<Allay> {
        override val identifier = minecraft("allay")
        private val IS_DANCING_DATA = EntityDataField("IS_DANCING")
        private val CAN_DUPLICATE_DATA = EntityDataField("CAN_DUPLICATE")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Allay {
            return Allay(session, entityType, data, position, rotation)
        }
    }
}
