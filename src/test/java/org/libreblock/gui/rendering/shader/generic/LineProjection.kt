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

/** The vertex math of generic/line/line.vsh. The direction is turned to one orientation; with [clip] (gizmo lines) the endpoint is first clipped against the unscaled view-space plane z = [CLIP_Z], so a line that passes behind the camera keeps its screen width, then [viewScale] applies and the endpoint moves [side] half widths across the line in screen space. A zero [direction] is a square point of [width] line widths, [side] 0 to 3 numbering its corners. */
object LineProjection {
    const val CLIP_Z = -0.05f

    private fun oriented(direction: Vec3f): Vec3f {
        val flip = direction.x < 0.0f || (direction.x == 0.0f && (direction.y < 0.0f || (direction.y == 0.0f && direction.z < 0.0f)))
        return if (flip) Vec3f(-direction.x, -direction.y, -direction.z) else direction
    }

    /** The world position the clipped endpoint is fogged at, or null when the whole line lies behind the clip plane. */
    fun fog(view: Mat4f, position: Vec3f, direction: Vec3f, clip: Boolean = true): Vec3f? {
        val oriented = oriented(direction)
        val z = (view * Vec4f(position.x, position.y, position.z, 1.0f)).z
        val dz = (view * Vec4f(oriented.x, oriented.y, oriented.z, 0.0f)).z
        if (!clip || z <= CLIP_Z) return position
        if (dz == 0.0f) return null
        val t = (CLIP_Z - z) / dz
        return Vec3f(position.x + oriented.x * t, position.y + oriented.y * t, position.z + oriented.z * t)
    }

    /** The clip-space position, or null when the whole line lies behind the clip plane. */
    fun vertex(view: Mat4f, projection: Mat4f, screen: Vec2f, lineWidth: Float, viewScale: Float, position: Vec3f, direction: Vec3f, side: Float, width: Float, clip: Boolean = true): Vec4f? {
        val oriented = oriented(direction)
        val viewPosition = view * Vec4f(position.x, position.y, position.z, 1.0f)
        val along = view * Vec4f(oriented.x, oriented.y, oriented.z, 0.0f)
        var x = viewPosition.x
        var y = viewPosition.y
        var z = viewPosition.z
        if (clip && z > CLIP_Z) {
            if (along.z == 0.0f) return null
            val t = (CLIP_Z - z) / along.z
            x += along.x * t
            y += along.y * t
            z += along.z * t
        }
        val start = projection * Vec4f(x * viewScale, y * viewScale, z * viewScale, 1.0f)
        if (direction.x == 0.0f && direction.y == 0.0f && direction.z == 0.0f) {
            val cx = if (side == 1.0f || side == 2.0f) 1.0f else -1.0f
            val cy = if (side >= 2.0f) 1.0f else -1.0f
            return Vec4f(start.x + cx * lineWidth * width / screen.x * start.w, start.y + cy * lineWidth * width / screen.y * start.w, start.z, start.w)
        }
        val delta = projection * Vec4f(along.x * viewScale, along.y * viewScale, along.z * viewScale, 0.0f)
        val sx = (delta.x * start.w - start.x * delta.w) * screen.x
        val sy = (delta.y * start.w - start.y * delta.w) * screen.y
        val length = sqrt(sx * sx + sy * sy)
        val ox = (if (length > 0.0f) -sy / length else 0.0f) * lineWidth * width / screen.x
        val oy = (if (length > 0.0f) sx / length else 1.0f) * lineWidth * width / screen.y
        return Vec4f(start.x + ox * side * start.w, start.y + oy * side * start.w, start.z, start.w)
    }
}
