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


package org.libreblock.gui.rendering.entities.feature.hitbox

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBAColor
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Debug entity hitbox geometry of spec rendering/camera, rules 65 to 69. */
object HitboxGeometry {
    val WHITE = RGBAColor(0xFF, 0xFF, 0xFF, 0xFF)
    val YELLOW = RGBAColor(0xFF, 0xFF, 0x00, 0xFF)
    val RED = RGBAColor(0xFF, 0x00, 0x00, 0xFF)
    val DRAGON = RGBAColor(0x3F, 0xFF, 0x00, 0xFF)
    val BLUE = RGBAColor(0x00, 0x00, 0xFF, 0xFF)
    const val RIDING_HEIGHT = 0.0625
    const val EYE_HALF = 0.01
    const val ARROW_LENGTH = 2.0

    /** Rule 67. */
    fun eye(aabb: AABB, eyeHeight: Double) = AABB(aabb.min.x, aabb.min.y + eyeHeight - EYE_HALF, aabb.min.z, aabb.max.x, aabb.min.y + eyeHeight + EYE_HALF, aabb.max.z)

    /** Rule 68: a dragon part's box moved by its own interpolated minus current position. */
    fun part(aabb: AABB, old: Vec3d, current: Vec3d, partial: Float) = aabb + (old - current) * (1.0 - partial.toDouble())

    /** Rule 66: [position] is the passenger riding position plus the interpolation offset. */
    fun riding(position: Vec3d, vehicleWidth: Double, width: Double): AABB {
        val half = minOf(vehicleWidth, width) / 2.0
        return AABB(position.x - half, position.y, position.z - half, position.x + half, position.y + RIDING_HEIGHT, position.z + half)
    }

    /** Rule 69: the shaft and the four head lines, each as start to end. */
    fun arrow(start: Vec3d, view: Vec3d): List<Pair<Vec3d, Vec3d>> {
        val tip = Vec3d(start.x + view.x * ARROW_LENGTH, start.y + view.y * ARROW_LENGTH, start.z + view.z * ARROW_LENGTH)
        val dx = tip.x - start.x
        val dy = tip.y - start.y
        val dz = tip.z - start.z
        val length = sqrt(dx * dx + dy * dy + dz * dz)
        val head = (length * 0.1).coerceIn(0.1, 1.0)
        val lines = mutableListOf(start to tip)
        if (length == 0.0) return lines
        val direction = Vec3d(dx / length, dy / length, dz / length)
        for ((y, z) in arrayOf(head to 0.0, -head to 0.0, 0.0 to head, 0.0 to -head)) {
            val offset = rotate(Vec3d(-head, y, z), direction)
            lines += Vec3d(tip.x + offset.x, tip.y + offset.y, tip.z + offset.z) to tip
        }
        return lines
    }

    /** Applies the shortest rotation taking +X to the unit [direction]. */
    fun rotate(vector: Vec3d, direction: Vec3d): Vec3d {
        var kx = 0.0
        var ky = -direction.z
        var kz = direction.y
        var norm = sqrt(ky * ky + kz * kz)
        val angle = acos(direction.x.coerceIn(-1.0, 1.0))
        if (norm < 1.0E-9) {
            if (direction.x > 0.0) return vector
            ky = 1.0; kz = 0.0; norm = 1.0
        }
        kx /= norm; ky /= norm; kz /= norm
        val c = cos(angle)
        val s = sin(angle)
        val dot = kx * vector.x + ky * vector.y + kz * vector.z
        return Vec3d(
            vector.x * c + (ky * vector.z - kz * vector.y) * s + kx * dot * (1.0 - c),
            vector.y * c + (kz * vector.x - kx * vector.z) * s + ky * dot * (1.0 - c),
            vector.z * c + (kx * vector.y - ky * vector.x) * s + kz * dot * (1.0 - c),
        )
    }
}
