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

package org.libreblock.data.registries.dimension

import org.libreblock.data.direction.Directions

/** Per-direction block shades of the dimension type key `cardinal_light`. */
enum class CardinalLight(val down: Float, val up: Float, val north: Float, val south: Float, val west: Float, val east: Float) {
    DEFAULT(0.5f, 1.0f, 0.8f, 0.8f, 0.6f, 0.6f),
    NETHER(0.9f, 0.9f, 0.8f, 0.8f, 0.6f, 0.6f),
    ;

    operator fun get(direction: Directions) = when (direction) {
        Directions.DOWN -> down
        Directions.UP -> up
        Directions.NORTH -> north
        Directions.SOUTH -> south
        Directions.WEST -> west
        Directions.EAST -> east
    }

    companion object {
        fun of(name: Any?) = if (name?.toString() == "nether") NETHER else DEFAULT
    }
}
