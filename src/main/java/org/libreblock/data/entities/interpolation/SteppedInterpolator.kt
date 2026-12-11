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
import org.libreblock.data.entities.interpolation.EntityAngles.lerp
import org.libreblock.data.entities.interpolation.EntityAngles.lerpAngle

/** Stepped handler (behaviors 8 to 11): weighted steps consumed at the total weight over the remaining ticks. */
class SteppedInterpolator(entity: Entity, override val steps: Int, val weight: Int) : EntityInterpolator(entity) {
    private val queue = ArrayDeque<Point>()
    private var target = Point(Vec3d.EMPTY, 0.0f, 0.0f, 0.0f)
    private var point = Point(Vec3d.EMPTY, 0.0f, 0.0f, 0.0f)
    var remaining = 0.0f
        private set
    var totalWeight = 0.0f
        private set

    override val targetPosition get() = target.position
    override val targetYaw get() = target.yaw
    override val targetPitch get() = target.pitch
    override val interpolating get() = remaining > 0.0f

    override fun start(path: InterpolationPath, yaw: Float, pitch: Float) {
        if (path.stepped && path.startImmediately) cancel()
        if (!interpolating) entity.physics.let { point = Point(it.position, it.rotation.yaw, it.rotation.pitch, 0.0f) }
        val end = path.end
        val added = when {
            same(end, target.position) || !path.stepped -> listOf(Point(end, yaw, pitch, weight.toFloat()))
            yaw == target.yaw && pitch == target.pitch -> path.steps.map { Point(it.position, yaw, pitch, it.offset.toFloat()) }
            else -> {
                val total = path.steps.sumOf { it.offset }
                var sum = 0
                path.steps.map {
                    sum += it.offset
                    val delta = sum.toFloat() / total
                    Point(it.position, lerpAngle(delta, target.yaw, yaw), lerp(delta, target.pitch, pitch), it.offset.toFloat())
                }
            }
        }
        for (step in added) {
            queue += step
            totalWeight += step.weight
        }
        target = Point(end, yaw, pitch, 0.0f)
        remaining = steps.toFloat()
    }

    override fun step(speed: Float) {
        var advance = speed * totalWeight / remaining
        totalWeight -= advance
        remaining -= speed
        while (queue.isNotEmpty()) {
            val step = queue.first()
            if (advance < step.weight) {
                val delta = advance / step.weight
                if (delta > 0.0f) point = Point(lerp(delta.toDouble(), point.position, step.position), lerpAngle(delta, point.yaw, step.yaw), lerp(delta, point.pitch, step.pitch), point.weight)
                step.weight -= advance
                break
            }
            advance -= step.weight
            point = step
            queue.removeFirst()
        }
        if (queue.isEmpty()) cancel()
        entity.physics.forceTeleport(point.position)
        entity.physics.setRotation(point.yaw, point.pitch)
    }

    override fun shift(delta: Vec3d) {
        target.position += delta
        point.position += delta
        for (step in queue) step.position += delta
    }

    override fun rotate(yaw: Float, pitch: Float) {
        for (entry in listOf(target, point) + queue) {
            entry.yaw += yaw
            entry.pitch += pitch
        }
    }

    override fun cancel() {
        queue.clear()
        remaining = 0.0f
        totalWeight = 0.0f
    }

    /** Queued steps, for tests. */
    val queued: List<Pair<Vec3d, Float>> get() = queue.map { it.position to it.yaw }

    private class Point(var position: Vec3d, var yaw: Float, var pitch: Float, var weight: Float)
}
