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

package org.libreblock.data.entities.interpolation

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.entities.Entity

/** A position path: a single end for a linear path, or absolute steps with tick offsets. */
class InterpolationPath(val steps: List<Step>, val stepped: Boolean = false, val startImmediately: Boolean = false) {
    val end: Vec3d get() = steps.last().position

    class Step(val position: Vec3d, val offset: Int)

    companion object {
        fun linear(position: Vec3d) = InterpolationPath(listOf(Step(position, 0)))
    }
}

/** Interpolation handler of entity/client-entities, behaviors 3 to 14. */
abstract class EntityInterpolator(val entity: Entity) {
    var lastPosition = Vec3d.EMPTY
        protected set
    var lastYaw = 0.0f
        protected set
    var lastPitch = 0.0f
        protected set

    abstract val interpolating: Boolean
    abstract val steps: Int
    abstract val targetPosition: Vec3d
    abstract val targetYaw: Float
    abstract val targetPitch: Float

    protected abstract fun start(path: InterpolationPath, yaw: Float, pitch: Float)
    protected abstract fun step(speed: Float)
    protected abstract fun shift(delta: Vec3d)
    protected abstract fun rotate(yaw: Float, pitch: Float)
    abstract fun cancel()

    protected open fun onStart() = Unit

    @Synchronized
    fun moveTo(path: InterpolationPath?, yaw: Float?, pitch: Float?) {
        val physics = entity.physics
        val active = interpolating
        val path = path ?: InterpolationPath.linear(if (active) targetPosition else physics.position)
        val yaw = yaw ?: if (active) targetYaw else physics.rotation.yaw
        val pitch = pitch ?: if (active) targetPitch else physics.rotation.pitch
        if (steps == 0) {
            entity.snap(path.end, yaw, pitch)
            cancel()
            return
        }
        if (active && same(targetPosition, path.end) && targetYaw == yaw && targetPitch == pitch) return
        start(path, yaw, pitch)
        record()
        onStart()
    }

    @Synchronized
    fun tick(speed: Float) {
        if (!interpolating) return cancel()
        val physics = entity.physics
        val delta = physics.position - lastPosition
        if (delta.length2() > SHIFT_THRESHOLD && isFree(targetPosition + delta)) shift(delta)
        rotate(physics.rotation.yaw - lastYaw, physics.rotation.pitch - lastPitch)
        step(speed)
        record()
    }

    /** A predicted move (behavior 14) shifts the target and the last applied position. */
    @Synchronized
    fun predict(delta: Vec3d) {
        if (isFree(targetPosition + delta)) shift(delta)
        lastPosition += delta
    }

    private fun record() {
        val physics = entity.physics
        lastPosition = physics.position
        lastYaw = physics.rotation.yaw
        lastPitch = physics.rotation.pitch
    }

    private fun isFree(position: Vec3d): Boolean {
        val aabb = entity.defaultAABB ?: return true
        return entity.session.world.isSpaceEmpty(entity, aabb + position, entities = true)
    }

    companion object {
        const val SHIFT_THRESHOLD = 1.0E-5f.toDouble()

        fun same(a: Vec3d, b: Vec3d) = a.x.compareTo(b.x) == 0 && a.y.compareTo(b.y) == 0 && a.z.compareTo(b.z) == 0
    }
}
