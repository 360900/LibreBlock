/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.texture

import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import java.util.TreeSet
import kotlin.math.min

/** Texture units a texture array keeps bound while it exists, its index in the shaders' uTextures array. */
class TextureUnits(limit: Int = MINIMUM, private val reservePicture: Boolean = false) {
    private val free = TreeSet<Int>()
    private var next = 0

    /** The driver's fragment texture image units, at most what a shader texture id can address */
    var limit: Int = min(limit, MAX)
        set(value) {
            val supported = min(value, MAX)
            val reserved = if (reservePicture) 1 else 0
            check(next + reserved <= supported) { "$next texture units already in use" }
            field = supported
        }

    /** The unit texel buffers bind to, past those of uTextures, so no sampler of another type shares it */
    val texelBuffer: Int get() = limit

    /** The unit of the terrain section buffer, next to [texelBuffer] */
    val sectionBuffer: Int get() = limit + 1

    /** The last array sampler belongs to the GUI's off-screen picture. Other textures cannot take it. */
    val picture: Int get() = if (reservePicture) limit - 1 else error("No GUI picture unit reserved")

    private val allocatable get() = if (reservePicture) picture else limit
    val used: Int get() = next - free.size + (limit - allocatable)
    val available: Boolean get() = free.isNotEmpty() || next < allocatable

    fun allocate(): Int {
        val index = free.pollFirst() ?: next
        check(index < allocatable) { "Texture unit array overflow: $index >= $allocatable" }
        if (index == next) next++
        return index
    }

    fun release(index: Int) {
        free += index
    }

    /** Sizes the shaders' uTextures array; TEXTURE_SWITCH(index, op) returns op applied to the sampler at a dynamic index */
    fun defines(): Map<String, Any> = mapOf(
        "TEXTURE_UNITS" to limit,
        "TEXTURE_SWITCH(index, op)" to (0 until limit).joinToString(" ", "switch (int(index)) {", " }") { " case $it: return op(uTextures[$it]);" },
    )

    companion object {
        /** Minimum fragment texture image units of OpenGL 3.3 */
        const val MINIMUM = 16
        const val MAX = ShaderTextureIds.MAX_ARRAYS
    }
}
