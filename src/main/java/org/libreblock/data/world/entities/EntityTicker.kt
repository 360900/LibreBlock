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

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.world.positions.ChunkPosition

/** Ticks the entities one after another on the ticking thread; entity ticks and their discards only run there. */
class EntityTicker(val entities: WorldEntities) {
    /** The ticking chunks of the running traversal, null between traversals. */
    private var ticking: Set<ChunkPosition>? = null
    private val discarded = ArrayList<Entity>()

    private fun tickEntity(entity: Entity, ticking: Set<ChunkPosition>) {
        if (entity.removed || entity.isFrozen) return
        entity.forceTick()

        for (passenger in entity.attachment.passengerList) {
            tickPassenger(entity, passenger, ticking)
        }
    }

    /** Passenger recursion (entity/interpolation-tracking 8c). */
    private fun tickPassenger(vehicle: Entity, entity: Entity, ticking: Set<ChunkPosition>) {
        if (entity.removed || entity.attachment.vehicle !== vehicle) {
            if (entity.attachment.vehicle === vehicle) entity.attachment.dismount()
            return
        }
        if (!entities.isTicking(entity) { it in ticking }) return

        entity.tickRiding()

        for (passenger in entity.attachment.passengerList) {
            tickPassenger(entity, passenger, ticking)
        }
    }

    /** Drops [entity] from the world, or once the running traversal ends when an entity tick discards it. */
    fun discard(entity: Entity) {
        if (ticking != null) discarded += entity else entities.remove(entity)
    }

    fun tick() {
        val snapshot = entities.snapshot()
        // Chunks loaded or unloaded meanwhile count from the next traversal on.
        val ticking = snapshot.firstOrNull()?.session?.world?.chunks?.tickingSnapshot() ?: return
        this.ticking = ticking
        try {
            for (entity in snapshot) {
                if (entity.attachment.vehicle != null || !entities.isTicking(entity) { it in ticking }) continue
                tickEntity(entity, ticking)
            }
        } finally {
            this.ticking = null
            val discarded = this.discarded.toList()
            this.discarded.clear()
            for (entity in discarded) entities.remove(entity)
        }
    }
}
