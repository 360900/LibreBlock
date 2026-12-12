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


package org.libreblock.physics.parts

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import kotlin.math.abs
import kotlin.math.sqrt

object EntityPushPhysics {
    private const val MIN_SEPARATION = 0.01f
    private const val STRENGTH = 0.05f
    private const val BOAT_GROWTH = 0.2f
    private const val BOAT_SHRINK = 0.01f

    private val Entity.team: Team? get() = if (this is PlayerEntity) additional.team else _uuid?.let { session.scoreboard.getTeam(it.toString()) }
    private val Team?.rule get() = this?.collisions ?: TeamCollisionRules.ALWAYS

    private fun canPush(pusher: Entity, target: Entity): Boolean {
        val a = pusher.team
        val b = target.team
        if (a.rule == TeamCollisionRules.NEVER || b.rule == TeamCollisionRules.NEVER) return false
        val allied = a != null && b != null && a.name == b.name
        if ((a.rule == TeamCollisionRules.PUSH_MATES || b.rule == TeamCollisionRules.PUSH_MATES) && allied) return false
        if (a.rule == TeamCollisionRules.PUSH_ENEMIES || b.rule == TeamCollisionRules.PUSH_ENEMIES) return allied
        return true
    }

    /** physics/movement 5a. */
    fun LocalPlayerPhysics.isPushable() = entity.health > 0.0 && entity.gamemode != Gamemodes.SPECTATOR && !isClimbing()

    private fun LocalPlayerPhysics.canBePushedBy(pusher: Entity, box: AABB): Boolean {
        val aabb = aabb ?: return false
        if (!box.intersects(aabb) || !isPushable() || entity.attachment.passengers.isNotEmpty()) return false
        val vehicle = entity.attachment.getRootVehicle()
        if (vehicle != null && (vehicle === pusher || vehicle === pusher.attachment.getRootVehicle())) return false
        return canPush(pusher, entity)
    }

    private fun LocalPlayerPhysics.push(pusher: Entity) {
        val dx = position.x - pusher.physics.position.x
        val dz = position.z - pusher.physics.position.z
        val separation = maxOf(abs(dx), abs(dz))
        if (separation < MIN_SEPARATION) return
        val scale = STRENGTH / if (separation >= 1.0) separation else sqrt(separation)
        velocity.x += dx * scale
        velocity.z += dz * scale
    }

    fun LocalPlayerPhysics.pushBy(pusher: LivingEntity) {
        if (pusher.health <= 0.0 || entity.isSleeping) return
        if (!canBePushedBy(pusher, pusher.physics.aabb ?: return)) return
        push(pusher)
    }

    fun LocalPlayerPhysics.pushBy(boat: Boat) {
        val aabb = boat.physics.aabb ?: return
        val box = AABB(aabb.min.x - BOAT_GROWTH, aabb.min.y + BOAT_SHRINK, aabb.min.z - BOAT_GROWTH, aabb.max.x + BOAT_GROWTH, aabb.max.y - BOAT_SHRINK, aabb.max.z + BOAT_GROWTH)
        if (!canBePushedBy(boat, box) || this.aabb!!.min.y > aabb.min.y) return
        push(boat)
    }

    fun LocalPlayerPhysics.pushByEntities() {
        for (other in entity.session.world.entities) {
            if (other is LocalPlayerEntity || other.attachment.vehicle != null) continue
            when (other) {
                is LivingEntity -> pushBy(other)
                is Boat -> pushBy(other)
            }
        }
    }
}
