/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.leash

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.decoration.LeashFenceKnotEntity
import org.libreblock.data.entities.entities.npc.villager.AbstractVillager
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.blocks.base.BlockBase
import org.libreblock.physics.entities.EntityPhysics
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.sign
import kotlin.math.sqrt

/** Quad leash offsets (front offset, front-back, left-right, height) of entity/client-entities 58. */
class QuadLeash(val front: Float, val frontBack: Float, val leftRight: Float, val height: Float) {

    fun offsets(width: Float, height: Float): List<Vec3d> {
        val x = (leftRight * width).toDouble()
        val y = (this.height * height).toDouble()
        val forward = ((frontBack + front) * width).toDouble()
        val back = ((front - frontBack) * width).toDouble()
        return listOf(Vec3d(-x, y, forward), Vec3d(-x, y, back), Vec3d(x, y, back), Vec3d(x, y, forward))
    }

    companion object {
        val LEASHED = QuadLeash(0.0f, 0.5f, 0.5f, 0.5f)
        val HORSE = QuadLeash(0.04f, 0.52f, 0.23f, 0.87f)
        val DONKEY = QuadLeash(0.04f, 0.41f, 0.18f, 0.73f)
        val CAMEL = QuadLeash(0.02f, 0.48f, 0.25f, 0.82f)
        val SNIFFER = QuadLeash(-0.01f, 0.63f, 0.38f, 1.15f)
        val BOAT = QuadLeash(0.0f, 0.64f, 0.382f, 0.88f)
        val HOLDER = QuadLeash(0.0f, 0.5f, 0.5f, 0.0f)
        val HAPPY_GHAST = QuadLeash(-0.03125f, 0.4375f, 0.46875f, 0.03125f)
    }
}

/** Leash end points of entity/client-entities 57 and 59. */
object Leash {

    /** Leash angular friction (other/corrections-1 statement 6.1): the movement block's friction × 0.91 on ground, else 0.8 in liquid or 0.91. */
    fun angularFriction(entity: Entity) = angularFriction(entity.physics.onGround, entity.physics.submersion.heights.isNotEmpty(), entity.physics.getOnState(EntityPhysics.FRICTION_OFFSET)?.block?.friction ?: BlockBase.DEFAULT_FRICTION)

    fun angularFriction(onGround: Boolean, liquid: Boolean, friction: Float) = if (onGround) friction * 0.91f else if (liquid) 0.8f else 0.91f

    fun position(entity: Entity, partial: Float): Vec3d = EntityAngles.lerp(partial.toDouble(), entity.physics.oldPosition, entity.physics.position)

    /** r: the negated interpolated body yaw (living) or yaw (others). */
    fun yaw(entity: Entity, partial: Float): Float {
        if (entity is LivingEntity) return -(entity.oldBodyYaw + partial * (entity.bodyYaw - entity.oldBodyYaw))
        val old = entity.physics.oldRotation.yaw
        return -(old + partial * (entity.physics.rotation.yaw - old))
    }

    fun start(leashed: Entity, partial: Float) = position(leashed, partial) + EntityAngles.rotateY(leashed.leashOffset(partial), yaw(leashed, partial))

    /** Rope start and end points: one single rope, or four quad ropes without slack. */
    fun ropes(leashed: Entity, holder: Entity, partial: Float, holderPartial: Float = partial, firstPerson: Boolean = false): List<Pair<Vec3d, Vec3d>> {
        val leashedQuad = leashed.quadLeash
        val holderQuad = holder.quadHolder
        if (leashedQuad == null || holderQuad == null) return listOf(start(leashed, partial) to ropePoint(holder, holderPartial, firstPerson))
        val leashedPosition = position(leashed, partial)
        val holderPosition = position(holder, holderPartial)
        val leashedYaw = yaw(leashed, partial)
        val holderYaw = yaw(holder, holderPartial)
        val starts = leashedQuad.offsets(leashed.dimensions.x, leashed.dimensions.y)
        val ends = holderQuad.offsets(holder.dimensions.x, holder.dimensions.y)
        return starts.indices.map { leashedPosition + EntityAngles.rotateY(starts[it], leashedYaw) to holderPosition + EntityAngles.rotateY(ends[it], holderYaw) }
    }

    /** Rope point of a holder (entity/client-entities 59). */
    fun ropePoint(holder: Entity, partial: Float, firstPerson: Boolean = false): Vec3d {
        val position = position(holder, partial)
        return when (holder) {
            is LeashFenceKnotEntity -> position.plus(y = 0.2)
            is AbstractVillager -> position + EntityAngles.rotateY(Vec3d(0.0, holder.dimensions.y - 1.0, 0.2), yaw(holder, partial))
            is PlayerEntity -> playerPoint(holder, position, partial, firstPerson)
            else -> position.plus(y = (0.7f * holder.eyeHeight).toDouble())
        }
    }

    private fun playerPoint(player: PlayerEntity, position: Vec3d, partial: Float, firstPerson: Boolean): Vec3d {
        val side = if (player.mainArm == Arms.RIGHT) -1.0 else 1.0
        val rotation = player.physics.rotation
        val old = player.physics.oldRotation
        val pitch = rotation.pitch + 0.5f * partial * (old.pitch - rotation.pitch)
        if (firstPerson) {
            val yaw = rotation.yaw + 0.5f * partial * (old.yaw - rotation.yaw)
            val eye = position.plus(y = player.eyeHeight.toDouble())
            return eye + EntityAngles.rotateY(EntityAngles.rotateX(Vec3d(0.39 * side, -0.6, 0.3), -pitch), -yaw)
        }
        val body = player.oldBodyYaw + partial * (player.bodyYaw - player.oldBodyYaw)
        if (player.isFlyingWithElytra || player.isRiptideAttacking) {
            val velocity = player.physics.velocity
            val look = EntityEffects.viewVector(old.pitch + partial * (rotation.pitch - old.pitch), player.oldHeadYaw + partial * (player.physics.headYaw - player.oldHeadYaw))
            val velocityLength = velocity.x * velocity.x + velocity.z * velocity.z
            val lookLength = look.x * look.x + look.z * look.z
            val roll = if (velocityLength > 0.0 && lookLength > 0.0) {
                val cos = (velocity.x * look.x + velocity.z * look.z) / sqrt(velocityLength * lookLength)
                sign(velocity.x * look.z - velocity.z * look.x) * acos(cos)
            } else 0.0
            val offset = EntityAngles.rotateZ(Vec3d(0.22 * side, -0.11, 0.85), -(roll * 180.0 / PI).toFloat())
            return position + EntityAngles.rotateY(EntityAngles.rotateX(offset, -pitch), -body)
        }
        if (player.pose == Poses.SWIMMING) return position + EntityAngles.rotateY(EntityAngles.rotateX(Vec3d(0.22 * side, 0.2, -0.15), -pitch), -body)
        return position + EntityAngles.rotateY(Vec3d(0.22 * side, player.dimensions.y - 1.0, if (player.pose == Poses.SNEAKING) -0.2 else 0.07), -body)
    }
}
