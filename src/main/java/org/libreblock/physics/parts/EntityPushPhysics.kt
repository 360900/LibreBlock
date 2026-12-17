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
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.WindCharge
import org.libreblock.data.entities.entities.ambient.Bat
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.Creaking
import org.libreblock.data.entities.entities.monster.Ghast
import org.libreblock.data.entities.entities.monster.Phantom
import org.libreblock.data.entities.entities.monster.Spider
import org.libreblock.data.entities.entities.monster.Warden
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import kotlin.math.abs
import kotlin.math.sqrt

/** Which entities are pushable and solid, and the pushes that reach the local player, see spec `block/signals-pushable` Part C. */
object EntityPushPhysics {
    private const val MIN_SEPARATION = 0.01f
    private const val STRENGTH = 0.05f
    private const val BOAT_GROWTH = 0.2f
    private const val BOAT_SHRINK = 0.01f
    private const val MIN_AREA = 1.0E-7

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

    /** Statement 22: the local player by its own game mode, another player by its tab list entry. */
    val Entity.isSpectator: Boolean
        get() = when (this) {
            is LocalPlayerEntity -> gamemode == Gamemodes.SPECTATOR
            is PlayerEntity -> uuid?.let { session.tabList.uuid[it] }?.entry?.gamemode == Gamemodes.SPECTATOR
            else -> false
        }

    /** Statement 22. */
    val Entity.isAlive: Boolean get() = !removed && (this !is LivingEntity || health > 0.0)

    val Entity.root: Entity get() = attachment.getRootVehicle() ?: this

    /** Statement 23. */
    private fun LivingEntity.onClimbable() = when (this) {
        is Phantom, is Ghast, is HappyGhast -> false
        is Spider -> isClimbing
        else -> physics().isClimbing()
    }

    private fun LivingEntity.livingPushable() = isAlive && !isSpectator && !onClimbable()

    /** Pushable table. */
    fun Entity.isPushable(): Boolean = when (this) {
        is Boat, is AbstractMinecart, is Parrot -> true
        is ArmorStand, is Bat -> false
        is AbstractHorse -> attachment.passengers.isEmpty()
        is Warden -> livingPushable() && pose != Poses.DIGGING && pose != Poses.EMERGING
        is Creaking -> livingPushable() && canMove
        is LivingEntity -> livingPushable()
        else -> false
    }

    /** Whether a test over [area] finds entity collisions at all (physics/movement 104). */
    fun hasArea(area: AABB) = (area.max.x - area.min.x + area.max.y - area.min.y + area.max.z - area.min.z) / 3.0 >= MIN_AREA

    /** Whether [other] is solid for the moving entity [mover], or for a bare box test without one (statement 26); [vehicle]: the mover is a boat or a minecart. */
    fun isCandidate(mover: Entity?, other: Entity, vehicle: Boolean = mover is Boat || mover is AbstractMinecart): Boolean {
        if (other === mover || other.isSpectator) return false
        if (mover is WindCharge && other is WindCharge) return false
        if (!other.isCollidableWith(mover) && !(vehicle && other.isPushable())) return false
        return mover == null || mover.root !== other.root
    }

    /** Statement 27: whether the push scan of [pusher] with the test box [box] finds the local player. */
    private fun LocalPlayerPhysics.foundBy(pusher: Entity, box: AABB): Boolean {
        val aabb = aabb ?: return false
        return pusher !== entity && box.intersects(aabb) && entity.isPushable() && canPush(pusher, entity)
    }

    /** Applies the push impulses between [pusher] and [target]. */
    private fun push(pusher: Entity, target: Entity) {
        if (pusher.root === target.root || pusher.isSpectator || pusher.noPhysics || target.noPhysics) return
        val dx = target.physics.position.x - pusher.physics.position.x
        val dz = target.physics.position.z - pusher.physics.position.z
        val separation = maxOf(abs(dx), abs(dz))
        if (separation < MIN_SEPARATION) return
        val scale = STRENGTH / if (separation >= 1.0) separation else sqrt(separation)
        if (pusher.attachment.passengers.isEmpty() && pusher.isPushable()) {
            pusher.physics.velocity.x -= dx * scale
            pusher.physics.velocity.z -= dz * scale
        }
        if (target.attachment.passengers.isEmpty() && target.isPushable()) {
            target.physics.velocity.x += dx * scale
            target.physics.velocity.z += dz * scale
        }
    }

    /** The push step of a living entity (statement 28, physics/movement 5a). */
    fun LocalPlayerPhysics.pushBy(pusher: LivingEntity) {
        if (pusher is Bat || pusher is ArmorStand || pusher is Parrot || entity.isSleeping) return
        if (!foundBy(pusher, pusher.physics.aabb ?: return)) return
        push(pusher, entity)
    }

    /** Pushes the local player away from a piston-moved experimental minecart. */
    fun LocalPlayerPhysics.pushBy(cart: AbstractMinecart) {
        if (entity.isSleeping) return
        val aabb = cart.physics.aabb ?: return
        val box = AABB(aabb.min.x - MIN_AREA, aabb.min.y - MIN_AREA, aabb.min.z - MIN_AREA, aabb.max.x + MIN_AREA, aabb.max.y + MIN_AREA, aabb.max.z + MIN_AREA)
        if (!foundBy(cart, box)) return
        push(cart, entity)
    }

    /** Pushes nearby pushable entities as a boat ticks. */
    fun Boat.pushEntities() {
        val aabb = physics.aabb ?: return
        val box = AABB(aabb.min.x - BOAT_GROWTH, aabb.min.y + BOAT_SHRINK, aabb.min.z - BOAT_GROWTH, aabb.max.x + BOAT_GROWTH, aabb.max.y - BOAT_SHRINK, aabb.max.z + BOAT_GROWTH)
        for (other in session.world.entities.snapshot()) {
            if (other === this || !other.isPushable()) continue
            val otherBox = other.physics.aabb ?: continue
            if (!box.intersects(otherBox)) continue
            if (other is Boat) {
                if (otherBox.min.y >= aabb.max.y) continue
            } else if (otherBox.min.y > aabb.min.y) continue
            if (!canPush(this, other)) continue
            push(this, other)
        }
    }
}
