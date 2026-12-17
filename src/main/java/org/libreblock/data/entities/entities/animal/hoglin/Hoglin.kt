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
package org.libreblock.data.entities.entities.animal.hoglin

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.Animal
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Hoglin(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    var attackTicks = 0
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            4 -> {
                attackTicks = 10
                repeat(2) { random.nextFloat() }
            }

            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val isImmuneToZombification: Boolean
        get() = data.getBoolean(IMMUNE_TO_ZOMBIFICATION_DATA, false)

    val isShaking: Boolean
        get() = isShaking(isImmuneToZombification)

    override val isBaby: Boolean
        get() = data.getBoolean(IS_BABY_DATA, super.isBaby)

    override fun onBabyChange(baby: Boolean) {
        attributes.getOrCreate(MinecraftAttributes.ATTACK_DAMAGE).base = if (baby) 0.5 else 6.0
    }

    /** Attack timer (entity/mob-client-ticks 39). */
    override fun movementStep() {
        if (attackTicks > 0) attackTicks--
        super.movementStep()
    }

    companion object : EntityFactory<Hoglin> {
        override val identifier = minecraft("hoglin")
        private val IS_BABY_DATA = EntityDataField("AGEABLE_IS_BABY")
        private val IMMUNE_TO_ZOMBIFICATION_DATA = EntityDataField("HOGLIN_IMMUNE_TO_ZOMBIFICATION")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Hoglin {
            return Hoglin(session, entityType, data, position, rotation)
        }
    }
}
