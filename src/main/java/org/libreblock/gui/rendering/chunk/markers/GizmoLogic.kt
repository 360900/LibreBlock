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

package org.libreblock.gui.rendering.chunk.markers

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.protocol.buffers.play.DebugStructureInfo
import kotlin.math.abs

/** Pure rules of rendering/block-breaking-outline, section "Technical markers and gizmos". */
object GizmoLogic {
    const val STROKE_WIDTH = 2.5f
    const val NEAR_PLANE = -0.05
    const val EPSILON = 1.0E-9
    const val WHITE = 0xFFFFFFFF.toInt()
    const val GREEN = 0xFF00FF00.toInt()
    const val BLUE = 0xFF0000FF.toInt()

    enum class Phase { SOLID, TRANSLUCENT, ALWAYS_ON_TOP }

    fun phase(argb: Int, onTop: Boolean) = when {
        onTop -> Phase.ALWAYS_ON_TOP
        argb ushr 24 == 0xFF -> Phase.SOLID
        else -> Phase.TRANSLUCENT
    }

    /** Clips a camera-relative line with view-space depths [z0] and [z1] to the near plane; null when it is dropped. */
    fun clip(start: Vec3d, end: Vec3d, z0: Double, z1: Double): Pair<Vec3d, Vec3d>? {
        val behind0 = z0 > NEAR_PLANE
        val behind1 = z1 > NEAR_PLANE
        if (behind0 && behind1) return null
        if (!behind0 && !behind1) return Pair(start, end)
        val d = z1 - z0
        if (abs(d) < EPSILON) return null
        val k = ((NEAR_PLANE - z0) / d).coerceIn(0.0, 1.0)
        val clipped = Vec3d(start.x + (end.x - start.x) * k, start.y + (end.y - start.y) * k, start.z + (end.z - start.z) * k)
        return if (behind0) Pair(clipped, end) else Pair(start, clipped)
    }

    data class Cuboid(val box: AABB, val color: Int, val width: Float)

    fun cuboid(min: BlockPosition, max: BlockPosition) = AABB(min.x.toDouble(), min.y.toDouble(), min.z.toDouble(), max.x + 1.0, max.y + 1.0, max.z + 1.0)

    /** The stroke cuboids of one debug structure; nothing unless the structures debug flag is [enabled]. */
    fun structures(info: DebugStructureInfo, enabled: Boolean): List<Cuboid> {
        if (!enabled) return emptyList()
        return listOf(Cuboid(cuboid(info.min, info.max), WHITE, STROKE_WIDTH)) + info.pieces.map { Cuboid(cuboid(it.min, it.max), if (it.isStart) GREEN else BLUE, STROKE_WIDTH) }
    }
}
