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

package org.libreblock.data.world.entities

import de.bixilon.kutil.collections.iterator.AsyncIteration.async
import de.bixilon.kutil.concurrent.pool.ThreadPool
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity

class EntityTicker(val entities: WorldEntities) {

    private fun tickEntity(entity: Entity) {
        if (entity.removed || entity.isFrozen) return
        if (!entity.tryTick()) {
            // not ticked
            return
        }

        for (passenger in entity.attachment.passengers.toList()) {
            tickPassenger(entity, passenger)
        }
    }

    /** Passenger recursion (entity/interpolation-tracking 8c). */
    private fun tickPassenger(vehicle: Entity, entity: Entity) {
        if (entity.removed || entity.attachment.vehicle !== vehicle) {
            if (entity.attachment.vehicle === vehicle) entity.attachment.dismount()
            return
        }
        if (entity !is PlayerEntity && !entity.isTicking) return

        entity.tickRiding()

        for (passenger in entity.attachment.passengers.toList()) {
            tickPassenger(entity, passenger)
        }
    }


    fun tick() {
        entities.snapshot().async(priority = ThreadPool.Priorities.HIGH) {
            if (it.attachment.vehicle != null || !it.isTicking) {
                return@async
            }
            tickEntity(it)
        }
    }
}
