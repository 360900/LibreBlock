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

package org.libreblock.gui.rendering.util.mesh.integrated

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import kotlin.math.sqrt

/** Lines for the line shader: each endpoint is stored twice, once per side, and both become one screen-space quad. */
class ScreenLineMeshBuilder(context: RenderContext, estimate: Int = 48) : QuadMeshBuilder(context, Struct, estimate) {

    fun addLine(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, dx: Float, dy: Float, dz: Float) {
        val length = sqrt(dx * dx + dy * dy + dz * dz)
        if (length == 0.0f) return
        ensureSize(1)
        val nx = dx / length
        val ny = dy / length
        val nz = dz / length
        data.add(x1, y1, z1, nx, ny, nz, 1.0f)
        data.add(x1, y1, z1, nx, ny, nz, -1.0f)
        data.add(x2, y2, z2, nx, ny, nz, -1.0f)
        data.add(x2, y2, z2, nx, ny, nz, 1.0f)
        addIndexQuad()
    }

    data class Struct(
        val position: Vec3f,
        val direction: Vec3f,
        val side: Float,
    ) {
        companion object : MeshStruct(Struct::class)
    }

    companion object {

        /** Clip position of a line vertex on [side] (+1 or -1) from the normalized device coordinates of both endpoints, as line.vsh computes it. */
        fun expand(side: Float, ndc1: Vec3f, ndc2: Vec3f, w: Float, screen: Vec2f, width: Float): Vec4f {
            val direction = ((Vec2f(ndc2.x, ndc2.y) - Vec2f(ndc1.x, ndc1.y)) * screen).normalize()
            var offset = Vec2f(-direction.y, direction.x) * width / screen
            if (offset.x < 0.0f) offset = -offset
            return Vec4f((ndc1.x + offset.x * side) * w, (ndc1.y + offset.y * side) * w, ndc1.z * w, w)
        }
    }
}
