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

package org.libreblock.gui.rendering.shader.pack.model

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.glint.GlintTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/** The quads of an item mesh before its pose, counterclockwise: [FLOATS] floats per vertex (position, uv in the layer, RGBA colour bits and special glint uv). [overlay] are those of the separate glint pass. */
class PackItemVertices(val data: FloatArray, private val list: List<Quad>, val overlay: PackItemVertices? = null) {
    val quads get() = list.size

    fun quad(index: Int) = list[index]

    /** Where the patterned shield takes its glint from, whatever texture its layers have */
    val shield: PackPlace? by lazy(LazyThreadSafetyMode.NONE) { list.firstOrNull { it.shield }?.place }

    /** [model] for quads of special models, which are drawn as entities are; [start] is the first float */
    class Quad(val texture: ShaderTexture, val start: Int, val normal: Vec3f, val emission: Int, val model: Boolean) {
        val glint = if (texture is GlintTexture) texture.mode else 0
        /** Drawn with the coordinates of the special glint */
        val special get() = !model && glint and ItemGlint.SPECIAL != 0
        val shield get() = (PackPlace.plain(texture) as? Texture)?.sprite?.id == ItemGlint.SHIELD_BASE

        /** How its alpha acts */
        val surface = ((if (texture is GlintTexture) texture.texture else texture) as? TextureSurface.Texture)?.surface ?: TextureSurface.DEFAULT

        /** The textures have their layers once the mesh is drawn */
        val place by lazy(LazyThreadSafetyMode.NONE) { PackPlace.of(texture) }
    }

    class Builder {
        private var data = FloatArray(16 * 4 * FLOATS)
        private var size = 0
        private val quads = ArrayList<Quad>()

        /** [reversed] for a quad that is clockwise */
        fun add(positions: FloatArray, offset: Vec3f, u: (Int) -> Float, v: (Int) -> Float, texture: ShaderTexture, rgba: Int, emission: Int, glintUV: FloatArray?, reversed: Boolean, model: Boolean) {
            if (size + 4 * FLOATS > data.size) data = data.copyOf(data.size * 2)
            val start = size
            for (index in 0 until 4) {
                val vertex = if (reversed) (4 - index) and 3 else index
                data[size++] = offset.x + positions[vertex * 3]
                data[size++] = offset.y + positions[vertex * 3 + 1]
                data[size++] = offset.z + positions[vertex * 3 + 2]
                data[size++] = u(vertex)
                data[size++] = v(vertex)
                data[size++] = Float.fromBits(rgba)
                data[size++] = glintUV?.get(vertex * 2) ?: 0.0f
                data[size++] = glintUV?.get(vertex * 2 + 1) ?: 0.0f
            }
            quads += Quad(texture, start, normal(start), emission, model)
        }

        private fun normal(start: Int): Vec3f {
            fun edge(from: Int, to: Int, axis: Int) = data[start + to * FLOATS + axis] - data[start + from * FLOATS + axis]
            val ax = edge(0, 2, 0); val ay = edge(0, 2, 1); val az = edge(0, 2, 2)
            val bx = edge(1, 3, 0); val by = edge(1, 3, 1); val bz = edge(1, 3, 2)
            return Vec3f(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx)
        }

        fun build(overlay: PackItemVertices?) = PackItemVertices(data.copyOf(size), quads, overlay)
    }

    companion object {
        /** The render state of the separate glint pass */
        val OVERLAY = RenderSettings(
            faceCulling = false, blending = true, depthMask = false, depth = DepthFunctions.EQUAL,
            sourceRGB = BlendingFunctions.SOURCE_COLOR, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.ZERO, destinationAlpha = BlendingFunctions.ONE,
        )

        const val FLOATS = 8
        const val COLOR = 5
        const val GLINT = 6
    }
}
