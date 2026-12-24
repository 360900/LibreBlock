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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBIterator
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.physics.parts.JumpPhysics.getBlockJumpFactor
import kotlin.math.sqrt

object AutoJumpPhysics {

    private fun LocalPlayerPhysics.collides(position: BlockPosition): Double? {
        val aabb = aabb ?: return null
        val iterator = WorldIterator(AABBIterator(position, position), entity.session.world, positionInfo.chunk)
        var top: Double? = null
        iterator.forEachCollision(EntityCollisionContext(entity, this, aabb)) { _, shape ->
            val max = when (shape) {
                is AABB -> shape.max.y
                is AABBList -> shape.maxOf { it.max.y }
                else -> return@forEachCollision
            }
            top = position.y + max
        }
        return top
    }

    private fun Shape.boxes(): Iterable<AABB> = when (this) {
        is AABB -> listOf(this)
        is AABBList -> this
        else -> emptyList()
    }

    private fun LocalPlayerPhysics.findObstacle(scanned: AABB, leftStart: Vec3d, leftEnd: Vec3d, rightStart: Vec3d, rightEnd: Vec3d): AABB? {
        val world = entity.session.world
        val context = EntityCollisionContext(entity, this, scanned)
        for (other in world.entities) {
            if (!EntityPushPhysics.isCandidate(entity, other)) continue
            val box = other.physics.aabb ?: continue
            if (box.intersects(scanned) && (box.hit(leftStart, leftEnd) || box.hit(rightStart, rightEnd))) return box
        }
        val min = BlockPosition(((scanned.min.x - 1.0E-7).floor - 1).clampX(), ((scanned.min.y - 1.0E-7).floor - 1).clampY(), ((scanned.min.z - 1.0E-7).floor - 1).clampZ())
        val max = BlockPosition(((scanned.max.x + 1.0E-7).floor + 1).clampX(), ((scanned.max.y + 1.0E-7).floor + 1).clampY(), ((scanned.max.z + 1.0E-7).floor + 1).clampZ())
        for (z in min.z..max.z) for (y in min.y..max.y) for (x in min.x..max.x) {
            val faces = (if (x == min.x || x == max.x) 1 else 0) + (if (y == min.y || y == max.y) 1 else 0) + (if (z == min.z || z == max.z) 1 else 0)
            if (faces == 3) continue
            val position = BlockPosition(x, y, z)
            val state = world[position] ?: continue
            if (faces == 2 && state.block.identifier != MinecraftBlocks.MOVING_PISTON) continue
            val iterator = WorldIterator(AABBIterator(position, position), world, positionInfo.chunk)
            val boxes = iterator.getCollisionShape(position, state, context)?.boxes() ?: continue
            if (faces == 1 && boxes.all { it.min.x >= 0.0 && it.min.y >= 0.0 && it.min.z >= 0.0 && it.max.x <= 1.0 && it.max.y <= 1.0 && it.max.z <= 1.0 }) continue
            for (box in boxes) {
                val moved = box + position
                if (moved.intersects(scanned) && (moved.hit(leftStart, leftEnd) || moved.hit(rightStart, rightEnd))) return moved
            }
        }
        return null
    }

    private fun AABB.hit(a: Vec3d, b: Vec3d): Boolean {
        return min.x < maxOf(a.x, b.x) && max.x > minOf(a.x, b.x) && min.y < maxOf(a.y, b.y) && max.y > minOf(a.y, b.y) && min.z < maxOf(a.z, b.z) && max.z > minOf(a.z, b.z)
    }

    fun LocalPlayerPhysics.updateAutoJump(movement: Vec3d, collision: Vec3d) {
        if (!autoJump || autoJumpRequest || !onGround || keys.sneak || entity.attachment.vehicle != null) return
        if (moveVector.x == 0.0f && moveVector.y == 0.0f || getBlockJumpFactor() < 1.0f) return
        val aabb = aabb ?: return
        val speed = movementSpeed
        var x = collision.x.toFloat()
        var z = collision.z.toFloat()
        var length2 = x * x + z * z
        val yaw = rotation.yaw * VanillaMath.DEGREES_TO_RADIANS
        val sin = VanillaMath.sin(yaw)
        val cos = VanillaMath.cos(yaw)
        if (length2 <= 0.001f) {
            val strafe = moveVector.x * speed
            val forward = moveVector.y * speed
            x = strafe * cos - forward * sin
            z = forward * cos + strafe * sin
            length2 = x * x + z * z
            if (length2 <= 0.001f) return
        }
        val inverse = 1.0f / sqrt(length2)
        val lookX = x * inverse
        val lookZ = z * inverse
        val pitch = rotation.pitch * VanillaMath.DEGREES_TO_RADIANS
        val pitchCos = VanillaMath.cos(pitch)
        if (lookX * (-sin * pitchCos) + lookZ * (cos * pitchCos) < -0.15f) return

        val ceiling = BlockPosition(position.x.floor.clampX(), aabb.max.y.floor.clampY(), position.z.floor.clampZ())
        if (collides(ceiling) != null || collides(ceiling + BlockPosition(0, 1, 0)) != null) return

        val width = entity.dimensions.x
        val height = entity.dimensions.y
        val reach = maxOf(speed * 7.0f, 1.0f / inverse)
        val start = position
        val end = start + Vec3d(collision.x, 0.0, collision.z) + Vec3d(lookX * reach, 0.0f, lookZ * reach)
        val scanned = AABB(minOf(start.x, end.x) - width, start.y, minOf(start.z, end.z) - width, maxOf(start.x, end.x) + width, start.y + height, maxOf(start.z, end.z) + width)
        val raise = Vec3d(0.0, 0.51f.toDouble(), 0.0)
        val side = Vec3d(lookZ * width * 0.5f, 0.0f, -lookX * width * 0.5f)
        val leftStart = start + raise + side
        val leftEnd = end + raise + side
        val rightStart = start + raise - side
        val rightEnd = end + raise - side

        val jumpBoost = entity.effects[MovementEffect.JumpBoost]
        val jumpHeight = if (jumpBoost == null) 1.2f else 1.2f + 0.75f * (jumpBoost.amplifier + 1)
        val obstacle = findObstacle(scanned, leftStart, leftEnd, rightStart, rightEnd) ?: return
        var top = obstacle.max.y.toFloat()
        val center = BlockPosition(((obstacle.min.x + obstacle.max.x) / 2).floor.clampX(), ((obstacle.min.y + obstacle.max.y) / 2).floor.clampY(), ((obstacle.min.z + obstacle.max.z) / 2).floor.clampZ())
        var head = ceiling
        var level = 1
        while (level < jumpHeight) {
            val shape = collides(center + BlockPosition(0, level, 0))?.toFloat()
            if (shape != null) {
                top = shape
                if (top - position.y > jumpHeight) return
            }
            if (level > 1) {
                head += BlockPosition(0, 1, 0)
                if (collides(head) != null) return
            }
            level++
        }
        val rise = (top - position.y).toFloat()
        if (rise > 0.5f && rise <= jumpHeight) autoJumpRequest = true
    }
}
