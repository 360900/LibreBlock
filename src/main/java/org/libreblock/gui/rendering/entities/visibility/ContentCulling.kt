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

package org.libreblock.gui.rendering.entities.visibility

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.RenderContext
import kotlin.math.sqrt

/** Leaves out what an entity that is never culled itself would draw outside of the picture. */
object ContentCulling {
    private const val MARGIN = 0.1

    /** Whether anything within [radius] of the origin of the camera-relative [matrix] can be in the picture. */
    fun visible(context: RenderContext, matrix: Mat4f, radius: Float): Boolean {
        if (!(radius < Float.MAX_VALUE)) return true
        val origin = matrix * Vec3f.EMPTY
        val offset = context.camera.offset.offset
        val center = Vec3d(origin.x.toDouble() + offset.x, origin.y.toDouble() + offset.y, origin.z.toDouble() + offset.z)
        val size = radius * scale(matrix) + MARGIN
        if (!center.x.isFinite() || !center.y.isFinite() || !center.z.isFinite() || !size.isFinite()) return true
        return context.camera.frustum.containsBox(center.x - size, center.y - size, center.z - size, center.x + size, center.y + size, center.z + size)
    }

    /** At least how much [matrix] can lengthen a vector. */
    private fun scale(matrix: Mat4f): Double {
        var sum = 0.0
        for (row in 0..2) for (column in 0..2) sum += matrix[row, column].toDouble().let { it * it }
        return sqrt(sum)
    }
}
