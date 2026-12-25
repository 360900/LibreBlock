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
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragonPart
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*
import java.util.concurrent.ConcurrentHashMap

class WorldEntities : Iterable<Entity> {
    private val idEntityMap: Int2ObjectOpenHashMap<Entity> = Int2ObjectOpenHashMap()
    private val entityIdMap: Object2IntOpenHashMap<Entity> = Object2IntOpenHashMap()
    private val entityUUIDMap: MutableMap<Entity, UUID> = mutableMapOf()
    private val uuidEntityMap: MutableMap<UUID, Entity> = mutableMapOf()
    val entities: MutableSet<Entity> by observedSet(mutableSetOf())
    private val ticker = EntityTicker(this)

    val lock = RWLock.rwlock()
    private val grid = EntityGrid()

    @Volatile
    private var cached: Snapshot? = null

    /** The sub-parts of the tracked ender dragons (entity/interpolation-tracking 5). */
    @Volatile
    var dragonParts: List<EnderDragonPart> = emptyList()
        private set

    /** Id of the removed vehicle that carried the local player (entity/interpolation-tracking 11a). */
    var formerVehicle: Int? = null

    /** Entities the running packet bundle added; they are not drawn before the rest of it is applied. */
    private val unfinished: MutableSet<Entity> = ConcurrentHashMap.newKeySet()
    @Volatile
    private var bundled = false

    val size: Int
        get() = lock.acquired { entities.size }

    /** An immutable copy, shared until the next change: every write clears it under the write lock. */
    fun snapshot(): List<Entity> = cached().all

    /** The entities of [snapshot] that another one can collide with, see [Entity.canBeSolid] */
    val solid: List<Entity> get() = cached().solid

    /** The players of [snapshot] */
    val players: List<PlayerEntity> get() = cached().players

    private fun cached() = cached ?: lock.acquired { cached ?: Snapshot(Collections.unmodifiableList(entities.toList())).also { cached = it } }

    private class Snapshot(val all: List<Entity>) {
        val solid = all.filter { it.canBeSolid }
        val players = all.filterIsInstance<PlayerEntity>()
    }

    /** entity/interpolation-tracking 2 and 3: the same id replaces, a tracked uuid keeps the newcomer out of the lookups. */
    fun add(entityId: Int?, entityUUID: UUID?, entity: Entity) {
        this[entityId]?.let { if (it !== entity) remove(it) }
        lock.locked {
            entity.removed = false
            entity._id = entityId
            entity._uuid = entityUUID
            val tracked = entityUUID?.let { uuidEntityMap[it] }
            if (tracked != null && tracked !== entity) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Entity with uuid $entityUUID is already tracked!" }
            } else {
                if (entityId != null) {
                    idEntityMap[entityId] = entity
                    entityIdMap[entity] = entityId
                }
                if (entityUUID != null) {
                    uuidEntityMap[entityUUID] = entity
                    entityUUIDMap[entity] = entityUUID
                }
            }
            if (bundled) unfinished += entity
            entities += entity
            grid.add(entity)
            cached = null
            if (entity is EnderDragon) dragonParts = dragonParts - entity.parts.toSet() + entity.parts
        }
    }

    /** Applies the packets of a bundle. */
    fun bundle(apply: () -> Unit) {
        bundled = true
        try {
            apply()
        } finally {
            bundled = false
            unfinished.clear()
        }
    }

    fun isUnfinished(entity: Entity) = bundled && entity in unfinished

    operator fun get(id: Int?): Entity? {
        if (id == null) return null
        return lock.acquired { idEntityMap[id] }
    }

    fun getId(entity: Entity): Int? = lock.acquired { entityIdMap[entity] }

    operator fun get(uuid: UUID): Entity? = lock.acquired { uuidEntityMap[uuid] }

    fun getUUID(entity: Entity): UUID? = lock.acquired { entityUUIDMap[entity] }

    operator fun contains(entity: Entity): Boolean = lock.acquired { entity in entities }

    /** Removal with reason discarded (entity/interpolation-tracking 5 and 6). */
    fun remove(entity: Entity) {
        val tracked = lock.locked {
            // the local player keeps its id and uuid: the next respawn brings it back under them
            if (entity !is LocalPlayerEntity) {
                entity._id = null
                entity._uuid = null
            }
            entity.removed = true
            if (!entities.remove(entity)) return@locked false
            grid.remove(entity)
            cached = null
            if (entity is EnderDragon) dragonParts = dragonParts - entity.parts.toSet()
            if (entityIdMap.containsKey(entity)) idEntityMap.remove(entityIdMap.removeInt(entity))
            entityUUIDMap.remove(entity)?.let { uuidEntityMap -= it }
            return@locked true
        }
        if (!tracked || entity.attachment == null) return // unsafeNull
        entity.attachment.dismount()
        entity.attachment.eject()
        entity.onRemove()
    }

    /** Removal asked for by an entity tick: kept in the world until the running traversal ends. */
    fun discard(entity: Entity) = ticker.discard(entity)

    fun remove(entityId: Int) {
        remove(this[entityId] ?: return)
    }

    /** In the ticking set (entity/interpolation-tracking 4). */
    fun isTicking(entity: Entity) = isTicking(entity) { entity.session.world.chunks.isTicking(it) }

    /** Players always tick, other entities while their chunk is [ticking]. */
    inline fun isTicking(entity: Entity, ticking: (ChunkPosition) -> Boolean) = entity is PlayerEntity || ticking(entity.physics.positionInfo.chunkPosition)

    override fun iterator(): Iterator<Entity> = snapshot().iterator()

    /** The entities whose boxes intersect [area], in the order of [snapshot]. */
    fun intersecting(area: AABB): List<Entity> = grid.intersecting(area)

    /** As [intersecting], only of the types that [type] accepts; it is asked with one entity for all of its type. */
    fun intersecting(area: AABB, type: (Entity) -> Boolean): List<Entity> = grid.intersecting(area, type)

    /** The closest player within [distance], spectators and dead ones too. */
    fun closestPlayer(position: Vec3d, distance: Double): PlayerEntity? {
        var closest: PlayerEntity? = null
        var closestDistance = Double.MAX_VALUE
        for (player in players) {
            val current = Vec3dUtil.distance2(player.physics.position, position)
            if (current > distance * distance || current >= closestDistance) continue
            closest = player
            closestDistance = current
        }
        return closest
    }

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
        formerVehicle = null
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
        remove.forEach(grid::remove)
        dragonParts = emptyList()
        cached = null
    }

    companion object {
        val CHECK_CLOSEST_PLAYER: (Entity) -> Boolean = check@{
            if (it !is PlayerEntity) {
                return@check false
            }
            if (it.gamemode == Gamemodes.SPECTATOR || !it.isAlive) {
                return@check false
            }
            return@check true
        }
    }
}
