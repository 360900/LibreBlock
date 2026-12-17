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
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.spread
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.animal.Animal
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

abstract class TamableAnimal(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override fun handleEvent(id: Int): Boolean {
        when (id) {
            6 -> spread(EntityEffects.SMOKE, 7, 0.5)
            7 -> spread(EntityEffects.HEART, 7, 0.5)
            else -> return super.handleEvent(id)
        }
        return true
    }


    private var tamed = false

    init {
        data.observe<Any>(FLAGS_DATA) {
            if (isTamed == tamed) return@observe
            tamed = isTamed
            onTamedChange(tamed)
        }
    }

    protected open fun onTamedChange(tamed: Boolean) = Unit

    private fun getTameableFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isSitting: Boolean
        get() = getTameableFlag(0x01)

    @get:SynchronizedEntityData
    val isTamed: Boolean
        get() = getTameableFlag(0x04)

    @get:SynchronizedEntityData
    val owner: UUID?
        get() = data.get(OWNER_DATA, null)

    override val team: Team?
        get() {
            super.team?.let { return it }
            if (!isTamed) return null
            var next = owner ?: return null
            // Without a cycle, every step resolves a different loaded entity.
            repeat(session.world.entities.size) {
                val living = session.world.entities[next] as? LivingEntity ?: return null
                if (living.removed) return null
                next = when (living) {
                    is TamableAnimal -> living.owner
                    is AbstractHorse -> living.owner
                    is Vex -> null
                    is PlayerEntity -> return session.scoreboard.getTeam(living.additional.name)
                    else -> return living.team
                } ?: return null
            }
            return null
        }

    fun loadOwner(uuid: UUID?) {
        data[OWNER_DATA] = uuid
        data[FLAGS_DATA] = if (uuid != null) 0x04 else 0
    }

    companion object {
        private val FLAGS_DATA = EntityDataField("TAMABLE_ENTITY_FLAGS")
        private val OWNER_DATA = EntityDataField("TAMABLE_ENTITY_OWNER_UUID")
    }
}
