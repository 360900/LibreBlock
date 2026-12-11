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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.observer.set.SetObserver.Companion.observedSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap
import java.util.*

class WorldEntities : Iterable<Entity> {
    private val idEntityMap: Int2ObjectOpenHashMap<Entity> = Int2ObjectOpenHashMap()
    private val entityIdMap: Object2IntOpenHashMap<Entity> = Object2IntOpenHashMap()
    private val entityUUIDMap: MutableMap<Entity, UUID> = mutableMapOf()
    private val uuidEntityMap: MutableMap<UUID, Entity> = mutableMapOf()
    val entities: MutableSet<Entity> by observedSet(mutableSetOf())
    private val ticker = EntityTicker(this)

    val lock = RWLock.rwlock()

    val size: Int
        get() = lock.acquired { entities.size }

    fun snapshot(): List<Entity> = lock.acquired { entities.toList() }

    fun add(entityId: Int?, entityUUID: UUID?, entity: Entity) = lock.locked {
        entity.removed = false
        if (entityId != null) {
            idEntityMap[entityId] = entity
            entityIdMap[entity] = entityId
        }
        if (entityUUID != null) {
            uuidEntityMap[entityUUID] = entity
            entityUUIDMap[entity] = entityUUID
            entity._uuid = entityUUID
        }
        entities += entity
    }

    operator fun get(id: Int?): Entity? {
        if (id == null) return null
        return lock.acquired { idEntityMap[id] }
    }

    fun getId(entity: Entity): Int? = lock.acquired { entityIdMap[entity] }

    operator fun get(uuid: UUID): Entity? = lock.acquired { uuidEntityMap[uuid] }

    fun getUUID(entity: Entity): UUID? = lock.acquired { entityUUIDMap[entity] }

    fun remove(entity: Entity) = lock.locked {
        entity._id = null
        entity._uuid = null
        if (entity !is LocalPlayerEntity) entity.removed = true
        if (entity !is LocalPlayerEntity && !entities.remove(entity)) {
            return@locked
        }
        entityIdMap.remove(entity)?.let { idEntityMap -= it }
        entityUUIDMap.remove(entity)?.let { uuidEntityMap -= it }
    }

    fun remove(entityId: Int) = lock.locked {
        val entity = idEntityMap.remove(entityId) ?: return@locked
        entity._id = null
        entity._uuid = null
        if (entity is LocalPlayerEntity) {
            idEntityMap.put(entityId, entity)
            return@locked
        }
        entities -= entity
        entityIdMap.removeInt(entity)
        val uuid = entityUUIDMap.remove(entity)
        if (uuid != null) {
            uuidEntityMap.remove(uuid)
        }
    }

    override fun iterator(): Iterator<Entity> = snapshot().iterator()

    fun getInRadius(position: Vec3d, distance: Double, check: (Entity) -> Boolean): List<Entity> {
        val result: MutableList<Entity> = mutableListOf()
        val distance2 = distance * distance
        lock.acquired {
            for (entity in this.entities) {
                if (Vec3dUtil.distance2(entity.physics.position, position) > distance2) {
                    continue
                }
                if (check(entity)) {
                    result += entity
                }
            }
        }
        return result
    }

    fun getClosestInRadius(position: Vec3d, distance: Double, check: (Entity) -> Boolean): Entity? {
        val entities = getInRadius(position, distance, check)
        var closestDistance = Double.MAX_VALUE
        var closestEntity: Entity? = null

        for (entity in entities) {
            val currentDistance = Vec3dUtil.distance2(entity.physics.position, position)
            if (currentDistance < closestDistance) {
                closestDistance = currentDistance
                closestEntity = entity
            }
        }

        return closestEntity
    }

    fun isEntityIn(shape: Shape, local: Boolean) = lock.acquired {
        for (entity in this.entities) {
            if (!entity.canRaycast && (entity !is LocalPlayerEntity || !local)) {
                continue
            }
            val aabb = entity.physics.aabb ?: continue

            if (shape.intersects(aabb)) {
                return@acquired true
            }
        }
        return@acquired false
    }

    fun tick() {
        ticker.tick()
    }

    fun clear(session: PlaySession, local: Boolean = false) = lock.locked {
        for (entity in this.entities) {
            entity._id = null
            entity._uuid = null
            if (!local && entity is LocalPlayerEntity) continue
            entityIdMap.remove(entity)?.let { idEntityMap.remove(it) }
            entityUUIDMap.remove(entity)?.let { uuidEntityMap.remove(it) }
        }
        val remove = this.entities.toMutableSet()
        remove -= session.player
        this.entities.removeAll(remove)
    }

    companion object {
        val CHECK_CLOSEST_PLAYER: (Entity) -> Boolean = check@{
            if (it !is PlayerEntity) {
                return@check false
            }
            if (it.gamemode == Gamemodes.SPECTATOR) {
                return@check false
            }
            return@check true
        }
    }
}
