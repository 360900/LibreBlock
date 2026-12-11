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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.registries.blocks.shapes.collision.CollisionPredicate
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.collision.CollisionShape
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import it.unimi.dsi.fastutil.floats.FloatArrayList
import kotlin.math.abs

object CollisionMovementPhysics {

    fun EntityPhysics<*>.collectCollisions(movement: Vec3d, aabb: AABB, predicate: CollisionPredicate? = null, borderQueryBox: AABB = aabb.extend(movement)): CollisionShape {
        return CollisionShape(this.entity.session.world, EntityCollisionContext(entity, this, aabb), aabb, movement, positionInfo.chunk, predicate, borderQueryBox)
    }

    private fun checkMovement(axis: Axes, originalValue: Double, offset: Vec3d, aabb: AABB, collisions: Shape): Double {
        var value = originalValue
        if (value == 0.0 || abs(value) < 1.0E-7) {
            return 0.0
        }
        value = collisions.calculateMaxDistance(aabb, offset, value, axis)
        return value
    }

    fun collide(movement: Vec3d, aabb: AABB, collisions: Shape): MVec3d {
        val length2 = movement.length2()
        if (length2 < 1.0E-7) return MVec3d.EMPTY

        val adjusted = MVec3d(movement)
        val offset = MVec3d.EMPTY

        adjusted.y = checkMovement(Axes.Y, adjusted.y, offset.unsafe, aabb, collisions)
        offset.y = adjusted.y

        val zPriority = adjusted.z > adjusted.x

        if (zPriority) {
            adjusted.z = checkMovement(Axes.Z, adjusted.z, offset.unsafe, aabb, collisions)
            offset.z = adjusted.z
        }

        adjusted.x = checkMovement(Axes.X, adjusted.x, offset.unsafe, aabb, collisions)
        offset.x = adjusted.x

        if (!zPriority) {
            adjusted.z = checkMovement(Axes.Z, adjusted.z, offset.unsafe, aabb, collisions)
        }


        if (adjusted.length2() > length2) {
            adjusted.clear()
        }

        return adjusted
    }

    fun resolve(movement: Vec3d, aabb: AABB, collisions: Shape): MVec3d {
        val adjusted = MVec3d(movement)
        val offset = MVec3d.EMPTY

        adjusted.y = checkMovement(Axes.Y, adjusted.y, offset.unsafe, aabb, collisions)
        offset.y = adjusted.y

        val zFirst = abs(adjusted.z) > abs(adjusted.x)
        if (zFirst) {
            adjusted.z = checkMovement(Axes.Z, adjusted.z, offset.unsafe, aabb, collisions)
            offset.z = adjusted.z
        }
        adjusted.x = checkMovement(Axes.X, adjusted.x, offset.unsafe, aabb, collisions)
        offset.x = adjusted.x
        if (!zFirst) {
            adjusted.z = checkMovement(Axes.Z, adjusted.z, offset.unsafe, aabb, collisions)
        }

        return adjusted
    }

    fun EntityPhysics<*>.collide(movement: Vec3d): MVec3d {
        val aabb = aabb ?: return MVec3d(movement)
        if (movement.length2() == 0.0) return MVec3d(movement)
        if (aabb.min.y <= BlockPosition.MIN_Y || aabb.max.y >= BlockPosition.MAX_Y) return MVec3d(movement) // TODO: also check movement

        val collisions = collectCollisions(movement, aabb)
        try {
            val collision = resolve(movement, aabb, collisions)
            if (stepHeight <= 0.0f) return collision

            return collideStepping(movement, collision, aabb)
        } finally {
            collisions.free()
        }
    }

    private fun EntityPhysics<*>.collideStepping(movement: Vec3d, collision: MVec3d, aabb: AABB): MVec3d {
        val blocked = movement.y < 0.0 && collision.y != movement.y
        if (!onGround && !blocked) return collision
        if (movement.x == collision.x && movement.z == collision.z) return collision

        val stepHeight = stepHeight
        val ground = if (blocked) aabb.offset(Vec3d(0.0, collision.y, 0.0)) else aabb
        var query = ground.extend(movement.x, stepHeight.toDouble(), movement.z)
        if (!blocked) query = query.extend(y = -STEP_EPSILON)

        val colliders = collectCollisions(Vec3d(movement.x, stepHeight.toDouble(), movement.z), ground, borderQueryBox = query)
        try {
            val resolved = collision.y.toFloat()
            val heights = FloatArrayList()
            colliders.forEachY(query) {
                val height = (it - ground.min.y).toFloat()
                if (height < 0.0f || height == resolved || height > stepHeight || heights.contains(height)) return@forEachY
                heights.add(height)
            }
            heights.sort(null)
            val distance = collision.xz.length2()
            for (index in 0 until heights.size) {
                val step = resolve(Vec3d(movement.x, heights.getFloat(index).toDouble(), movement.z), ground, colliders)
                if (step.xz.length2() <= distance) continue
                step.y -= aabb.min.y - ground.min.y
                return step
            }
            return collision
        } finally {
            colliders.free()
        }
    }

    private const val STEP_EPSILON = 1.0E-5f.toDouble()
}
