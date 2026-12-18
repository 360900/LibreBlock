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

package org.libreblock.gui.rendering.shader.generic

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import kotlin.math.sqrt

/** The vertex math of generic/line/line.vsh: the endpoint is clipped against the view-space plane z = [CLIP_Z], so a line that passes behind the camera keeps its screen width, then moved [side] half widths across the line in screen space. A zero [direction] is a square point of [width] line widths, [side] 0 to 3 numbering its corners. */
object LineProjection {
    const val CLIP_Z = -0.05f

    /** The clip-space position, or null when the whole line lies behind the clip plane. */
    fun vertex(view: Mat4f, projection: Mat4f, screen: Vec2f, lineWidth: Float, viewScale: Float, position: Vec3f, direction: Vec3f, side: Float, width: Float): Vec4f? {
        val viewPosition = view * Vec4f(position.x, position.y, position.z, 1.0f)
        val along = view * Vec4f(direction.x, direction.y, direction.z, 0.0f)
        var x = viewPosition.x * viewScale
        var y = viewPosition.y * viewScale
        var z = viewPosition.z * viewScale
        val dx = along.x * viewScale
        val dy = along.y * viewScale
        val dz = along.z * viewScale
        if (z > CLIP_Z) {
            if (dz == 0.0f) return null
            val t = (CLIP_Z - z) / dz
            x += dx * t
            y += dy * t
            z += dz * t
        }
        if (dx == 0.0f && dy == 0.0f && dz == 0.0f) {
            val clip = projection * Vec4f(x, y, z, 1.0f)
            val cx = if (side == 1.0f || side == 2.0f) 1.0f else -1.0f
            val cy = if (side >= 2.0f) 1.0f else -1.0f
            return Vec4f(clip.x + cx * lineWidth * width / screen.x * clip.w, clip.y + cy * lineWidth * width / screen.y * clip.w, clip.z, clip.w)
        }
        val away = if (dz > 0.0f) -1.0f else 1.0f
        val start = projection * Vec4f(x, y, z, 1.0f)
        val end = projection * Vec4f(x + dx * away, y + dy * away, z + dz * away, 1.0f)
        val sx = (end.x / end.w - start.x / start.w) * screen.x
        val sy = (end.y / end.w - start.y / start.w) * screen.y
        val length = sqrt(sx * sx + sy * sy)
        var ox = (if (length > 0.0f) -sy / length else 0.0f) * lineWidth * width / screen.x
        var oy = (if (length > 0.0f) sx / length else 1.0f) * lineWidth * width / screen.y
        if (ox < 0.0f) {
            ox = -ox
            oy = -oy
        }
        return Vec4f((start.x / start.w + ox * side) * start.w, (start.y / start.w + oy * side) * start.w, start.z, start.w)
    }
}
