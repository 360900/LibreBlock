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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.PlaySession

abstract class AgeableMob(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : PathfinderMob(session, entityType, data, position, rotation), Ageable {

    @get:SynchronizedEntityData
    override val isBaby: Boolean get() = data.getBoolean(BABY, false)

    override val isBabyForSize: Boolean get() = isBaby

    @get:SynchronizedEntityData
    override var ageLocked: Boolean
        get() = data.getBoolean(AGE_LOCKED, false)
        set(value) {
            data[AGE_LOCKED] = value
        }

    override var dandelionCooldown = 0

    override fun movementStep() {
        tickDandelion()
        super.movementStep()
    }


    private var baby = false

    init {
        data.observe<Any>(BABY) {
            refreshDimensions()
            if (isBaby == baby) return@observe
            baby = isBaby
            onBabyChange(baby)
        }
    }

    protected open fun onBabyChange(baby: Boolean) = Unit

    companion object {
        val BABY = EntityDataField("AGEABLE_IS_BABY")
        val AGE_LOCKED = EntityDataField("AGEABLE_AGE_LOCKED")
    }
}
