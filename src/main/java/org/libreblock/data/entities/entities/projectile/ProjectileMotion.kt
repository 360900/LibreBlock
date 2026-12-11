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

package org.libreblock.data.entities.entities.projectile

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.iterator.WorldIterator
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Shared projectile client simulation of entity/client-entities 39. */
object ProjectileMotion {
    val BUBBLE = minecraft("bubble")
    private const val DEGREES = (180.0 / PI)
    private const val MARGIN = 1.0E-7

    class BlockHit(val position: Vec3d)

    val Entity.inWater: Boolean get() = physics.submersion[WaterFluid] > 0.0

    /** 4 bubbles at [position] − [velocity] × 0.25 with [velocity]. */
    fun Entity.bubbles(position: Vec3d, velocity: Vec3d) {
        repeat(4) { particle(BUBBLE, position - velocity * 0.25, velocity) }
    }

    private fun shift(base: Float, target: Float): Float {
        var value = base
        while (target - value < -180.0f) value -= 360.0f
        while (target - value >= 180.0f) value += 360.0f
        return value
    }

    private fun lerp(base: Float, target: Float, factor: Float): Float {
        val shifted = shift(base, target)
        return shifted + factor * (target - shifted)
    }

    /** Rule A: towards the motion from [base]. */
    fun ruleA(velocity: Vec3d, base: EntityRotation, yaw: Float = (atan2(velocity.x, velocity.z) * DEGREES).toFloat()): EntityRotation {
        val pitch = (atan2(velocity.y, sqrt(velocity.x * velocity.x + velocity.z * velocity.z)) * DEGREES).toFloat()
        return EntityRotation(lerp(base.yaw, yaw, 0.2f), lerp(base.pitch, pitch, 0.2f))
    }

    /** Rule B: towards the motion from the old rotation by [factor], only for a nonzero velocity. */
    fun ruleB(velocity: Vec3d, old: EntityRotation, factor: Float): EntityRotation? {
        if (velocity.x == 0.0 && velocity.y == 0.0 && velocity.z == 0.0) return null
        val horizontal = sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
        val yaw = (atan2(velocity.z, velocity.x) * DEGREES).toFloat() + 90.0f
        val pitch = (atan2(horizontal, velocity.y) * DEGREES).toFloat() - 90.0f
        return EntityRotation(lerp(old.yaw, yaw, factor), lerp(old.pitch, pitch, factor))
    }

    /** First block collision shape hit by the segment from the position along [delta]. */
    fun Entity.clip(delta: Vec3d): BlockHit? {
        val start = physics.position
        val end = start + delta
        val area = AABB(min(start.x, end.x) - MARGIN, min(start.y, end.y) - MARGIN, min(start.z, end.z) - MARGIN, max(start.x, end.x) + MARGIN, max(start.y, end.y) + MARGIN, max(start.z, end.z) + MARGIN)
        var best = Double.POSITIVE_INFINITY
        WorldIterator(area, session.world, physics.positionInfo.chunk).forEachCollision(EntityCollisionContext(this, aabb = area)) { position, shape ->
            val hit = (shape + position).raycast(start, delta) ?: return@forEachCollision
            if (hit.inside || hit.distance < 0.0 || hit.distance > 1.0 || hit.distance >= best) return@forEachCollision
            best = hit.distance
        }
        if (best == Double.POSITIVE_INFINITY) return null
        return BlockHit(start + delta * best)
    }
}
