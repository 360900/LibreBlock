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

package org.libreblock.data.registries.blocks.shapes

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape

/** A box in sixteenths of a block. See spec `block/shapes`. */
internal data class Box(
    val x1: Double,
    val y1: Double,
    val z1: Double,
    val x2: Double,
    val y2: Double,
    val z2: Double,
) {
    val empty get() = (x2 - x1) * SIXTEENTH < THRESHOLD || (y2 - y1) * SIXTEENTH < THRESHOLD || (z2 - z1) * SIXTEENTH < THRESHOLD

    fun aabb() = AABB(x1 * SIXTEENTH, y1 * SIXTEENTH, z1 * SIXTEENTH, x2 * SIXTEENTH, y2 * SIXTEENTH, z2 * SIXTEENTH)

    fun offset(offset: Vec3d) = Box(x1 + offset.x * 16, y1 + offset.y * 16, z1 + offset.z * 16, x2 + offset.x * 16, y2 + offset.y * 16, z2 + offset.z * 16)

    fun east() = Box(16 - z2, y1, x1, 16 - z1, y2, x2)
    fun south() = Box(16 - x2, y1, 16 - z2, 16 - x1, y2, 16 - z1)
    fun west() = Box(z1, y1, 16 - x2, z2, y2, 16 - x1)
    fun up() = Box(x1, 16 - z2, y1, x2, 16 - z1, y2)
    fun down() = Box(x1, z1, 16 - y2, x2, z2, 16 - y1)

    companion object {
        const val SIXTEENTH = 1.0 / 16.0
        private const val THRESHOLD = 1.0E-7
    }
}

internal fun box(x1: Double = 0.0, y1: Double = 0.0, z1: Double = 0.0, x2: Double = 16.0, y2: Double = 16.0, z2: Double = 16.0) = Box(x1, y1, z1, x2, y2, z2)

internal val FULL_SHAPE = listOf(box())

internal fun List<Box>.shape(): Shape? {
    if (size == 1) return this[0].let { if (it.empty) null else it.aabb() }
    val boxes = filterNot { it.empty }
    return when (boxes.size) {
        0 -> null
        1 -> boxes[0].aabb()
        else -> AABBList(*boxes.map { it.aabb() }.toTypedArray())
    }
}

/** Directions clockwise: north, east, south, west. */
internal val HORIZONTAL = listOf("north", "east", "south", "west")

internal fun String?.horizontal() = if (this != null && this in HORIZONTAL) this else "north"

internal fun clockwise(direction: String?) = HORIZONTAL[(HORIZONTAL.indexOf(direction.horizontal()) + 1) % HORIZONTAL.size]

internal fun counterClockwise(direction: String?) = HORIZONTAL[(HORIZONTAL.indexOf(direction.horizontal()) + HORIZONTAL.size - 1) % HORIZONTAL.size]

/** Turns the north form to [direction]. */
internal fun List<Box>.turn(direction: String?): List<Box> = when (direction.horizontal()) {
    "east" -> map { it.east() }
    "south" -> map { it.south() }
    "west" -> map { it.west() }
    else -> this
}

internal fun List<Box>.turnUp() = map { it.up() }
internal fun List<Box>.turnDown() = map { it.down() }

internal fun List<Box>.horizontal(direction: String?) = turn(direction)

internal fun List<Box>.allDirections(facing: String?): List<Box> = when (facing) {
    "up" -> turnUp()
    "down" -> turnDown()
    else -> horizontal(facing)
}

internal fun List<Box>.horizontalAxis(axis: String?) = if (axis == "x") map { it.east() } else this

internal fun List<Box>.allAxis(axis: String?) = when (axis) {
    "x" -> map { it.east() }
    "y" -> map { it.down() }
    else -> this
}

/** Attach set: `face` wall/floor/ceiling and `facing`. */
internal fun List<Box>.attach(face: String?, facing: String?): List<Box> = when (face) {
    "floor" -> turnUp().horizontal(facing)
    "ceiling" -> turnDown().map { it.south() }.horizontal(facing)
    else -> horizontal(facing)
}

internal fun List<Box>.offset(offset: Vec3d) = map { it.offset(offset) }
