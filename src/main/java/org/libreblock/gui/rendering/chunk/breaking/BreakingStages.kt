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

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.positions.BlockPosition
import kotlin.math.floor

/** Block breaking overlay rules (rendering/terrain, Breaking overlay) */
object BreakingStages {
    const val STAGES = 10
    const val MAX_DISTANCE = 1024.0
    const val EXPIRY = 400L
    const val EXPIRY_CHECK = 20L

    /** The stage of the local player's own mining progress, -1 removes the entry */
    fun stage(progress: Float): Int {
        if (progress <= 0.0f) return -1
        return floor(progress * STAGES).toInt()
    }

    fun isVisible(stage: Int) = stage in 0 until STAGES

    fun isInRange(camera: Vec3d, position: BlockPosition): Boolean {
        val x = position.x + 0.5 - camera.x
        val y = position.y + 0.5 - camera.y
        val z = position.z + 0.5 - camera.z
        return x * x + y * y + z * z <= MAX_DISTANCE
    }

    /** If the entry ([stage], [id]) is drawn instead of ([otherStage], [otherId]) at the same position */
    fun wins(stage: Int, id: Int, otherStage: Int, otherId: Int): Boolean {
        if (stage != otherStage) return stage > otherStage
        return id > otherId
    }

    fun isExpired(time: Long, updated: Long) = time - updated > EXPIRY

    /** Texture coordinates of a corner at [x], [y], [z] (relative to the block origin) of a quad facing [direction] */
    fun decal(direction: Directions, x: Float, y: Float, z: Float, uv: FloatArray, offset: Int) {
        val u: Float
        val v: Float
        when (direction) {
            Directions.UP -> { u = x; v = z }
            Directions.DOWN -> { u = x; v = -z }
            Directions.NORTH -> { u = -x; v = -y }
            Directions.SOUTH -> { u = x; v = -y }
            Directions.WEST -> { u = -z; v = -y }
            Directions.EAST -> { u = z; v = -y }
        }
        uv[offset] = u
        uv[offset + 1] = v
    }
}
