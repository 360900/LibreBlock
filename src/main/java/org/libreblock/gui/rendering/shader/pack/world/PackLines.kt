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

package org.libreblock.gui.rendering.shader.pack.world

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies.staged
import kotlin.math.sqrt

/** Draws the outline of the targeted block with the shaders of a resource pack. The render state is set by whoever draws. */
class PackLines(private val backend: PackShaderBackend, private val frame: PackFrame, private val programs: (PackShaderVariant) -> PackProgram?) {
    private val vertices = PackVertices(PackShaderFamilies.LINE.stride)

    /** Draws [lines], six coordinates each, that are [width] pixels wide */
    fun draw(lines: FloatArray, color: RGBAColor, width: Float, opaque: Boolean, biased: Boolean): Boolean {
        val variants = if (!opaque) if (backend.stage == 0) TRANSLUCENT else UNSORTED else if (biased) BIASED else SOLID
        val program = programs(variants.getOrNull(backend.stage) ?: return false) ?: return false
        vertices.clear()
        add(vertices, lines, frame.world(), color, width)
        frame.fog()
        return backend.shape(program, null, vertices.data, vertices.quads * 4, PackShape.LINES, id = null)
    }

    companion object {
        private val SOLID = PackShaderFamilies.LINES.staged("lines_solid")
        private val BIASED = PackShaderFamilies.LINES.staged("lines_solid_with_depth_bias")
        private val TRANSLUCENT = PackShaderFamilies.LINES.staged("lines_translucent")
        private val UNSORTED = PackShaderFamilies.LINES.staged("lines_translucent_no_depth_write")

        /** Both sides of the start, then both of the end, of each line seen from [camera] */
        fun add(vertices: PackVertices, lines: FloatArray, camera: Vec3f, color: RGBAColor, width: Float) {
            vertices.ensure(lines.size / 6)
            for (line in lines.indices step 6) {
                val x = lines[line + 3] - lines[line]
                val y = lines[line + 4] - lines[line + 1]
                val z = lines[line + 5] - lines[line + 2]
                val length = sqrt(x * x + y * y + z * z)
                if (length == 0.0f) continue
                val normal = PackVertices.normal(x / length, y / length, z / length)
                for (vertex in 0 until 4) {
                    val end = line + vertex / 2 * 3
                    vertices.add(lines[end] - camera.x, lines[end + 1] - camera.y, lines[end + 2] - camera.z)
                    vertices.add(PackVertices.color(color.rgba))
                    vertices.add(normal)
                    vertices.add(width)
                }
            }
        }
    }
}
