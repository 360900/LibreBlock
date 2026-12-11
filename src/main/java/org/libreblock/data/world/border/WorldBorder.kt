/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.border

import de.bixilon.kmath.vec.vec2.d.Vec2d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.border.area.BorderArea
import org.libreblock.data.world.border.area.DynamicBorderArea
import org.libreblock.data.world.border.area.StaticBorderArea
import org.libreblock.data.world.positions.BlockPosition
import kotlin.math.abs
import kotlin.math.floor

class WorldBorder {
    var center: Vec2d = Vec2d.EMPTY
        set(value) {
            field = value
            area.onCenterChange()
        }

    var absoluteLimit: Int = DEFAULT_ABSOLUTE_LIMIT
        set(value) {
            require(value >= 0 || value == Int.MIN_VALUE) { "Invalid absolute limit: $value" }
            field = value
            area.onAbsoluteLimitChange()
        }

    var warningBlocks: Int = DEFAULT_WARNING_BLOCKS
    var warningTime: Int = DEFAULT_WARNING_TIME

    var area: BorderArea = StaticBorderArea(this, DEFAULT_SIZE)

    val size: Double get() = area.size
    val lerpTarget: Double get() = area.lerpTarget
    val lerpSpeed: Double get() = area.lerpSpeed
    val state: WorldBorderState get() = area.state
    val shape: WorldBorderShape get() = area.shape

    fun minX(partial: Float = 0.0f) = area.minX(partial)
    fun maxX(partial: Float = 0.0f) = area.maxX(partial)
    fun minZ(partial: Float = 0.0f) = area.minZ(partial)
    fun maxZ(partial: Float = 0.0f) = area.maxZ(partial)

    fun setSize(size: Double) {
        area = StaticBorderArea(this, size)
    }

    fun lerpSize(from: Double, to: Double, duration: Long) {
        area = if (from == to) StaticBorderArea(this, to) else DynamicBorderArea(this, from, to, duration)
    }

    fun initialize(center: Vec2d, oldSize: Double, newSize: Double, duration: Long, absoluteLimit: Int, warningBlocks: Int, warningTime: Int) {
        this.center = center
        if (duration > 0L) lerpSize(oldSize, newSize, duration) else setSize(newSize)
        this.absoluteLimit = absoluteLimit
        this.warningBlocks = warningBlocks
        this.warningTime = warningTime
    }

    fun isInside(x: Double, z: Double, margin: Double = 0.0): Boolean {
        return x >= minX() - margin && x < maxX() + margin && z >= minZ() - margin && z < maxZ() + margin
    }

    fun isInside(blockPosition: BlockPosition): Boolean = isInside(blockPosition.x.toDouble(), blockPosition.z.toDouble())
    fun isInside(position: Vec3d): Boolean = isInside(position.x, position.z)
    fun isInside(box: AABB): Boolean = isInside(box.min.x, box.min.z) && isInside(box.max.x - BOX_MAX_INSET, box.max.z - BOX_MAX_INSET)

    fun isOutside(blockPosition: BlockPosition): Boolean = !isInside(blockPosition)
    fun isOutside(position: Vec3d): Boolean = !isInside(position)
    fun isOutside(x: Double, z: Double): Boolean = !isInside(x, z)
    fun isOutside(box: AABB): Boolean = !isInside(box)

    operator fun contains(position: BlockPosition) = isInside(position)
    operator fun contains(position: Vec3d) = isInside(position)
    operator fun contains(box: AABB) = isInside(box)

    fun getDistanceTo(position: Vec3d): Double = getDistanceTo(position.x, position.z)

    fun getDistanceTo(x: Double, z: Double): Double {
        return minOf(x - minX(), maxX() - x, z - minZ(), maxZ() - z)
    }

    fun isClose(x: Double, z: Double, box: AABB): Boolean {
        val k = maxOf(abs(box.max.x - box.min.x), abs(box.max.z - box.min.z), 1.0)
        return getDistanceTo(x, z) < 2.0 * k && isInside(x, z, k)
    }

    fun warningDistance(): Double {
        val moving = minOf(lerpSpeed * warningTime.toDouble(), abs(lerpTarget - size))
        return maxOf(warningBlocks.toDouble(), moving)
    }

    fun clip(start: Vec3d, hit: Vec3d): WorldBorderHit? {
        if (!isInside(start.x, start.z) || isInside(hit.x, hit.z)) return null
        val position = Vec3d(clamp(hit.x, minX(), maxX() - BOX_MAX_INSET), hit.y, clamp(hit.z, minZ(), maxZ() - BOX_MAX_INSET))
        val delta = hit - start
        val direction = Directions.VALUES.maxBy { it.x * delta.x + it.y * delta.y + it.z * delta.z }
        return WorldBorderHit(position, BlockPosition(floor(position.x).toInt(), floor(position.y).toInt(), floor(position.z).toInt()), direction)
    }

    fun tick() {
        area = area.tick()
    }

    fun reset() {
        center = Vec2d.EMPTY
        absoluteLimit = DEFAULT_ABSOLUTE_LIMIT
        warningBlocks = DEFAULT_WARNING_BLOCKS
        warningTime = DEFAULT_WARNING_TIME
        area = StaticBorderArea(this, DEFAULT_SIZE)
    }

    companion object {
        const val DEFAULT_SIZE = 59999968.0
        const val DEFAULT_ABSOLUTE_LIMIT = 29999984
        const val DEFAULT_WARNING_BLOCKS = 5
        const val DEFAULT_WARNING_TIME = 15
        val BOX_MAX_INSET = 1.0E-5f.toDouble()

        private fun clamp(value: Double, min: Double, max: Double) = if (value < min) min else minOf(value, max)

        fun clampEdge(value: Double, limit: Int): Double {
            val min = (-limit).toDouble()
            val max = limit.toDouble()
            require(min <= max) { "Invalid absolute limit: $limit" }
            return value.coerceIn(min, max)
        }
    }
}
