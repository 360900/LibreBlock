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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.textures.atlas.TextureSectionMeta
import kotlin.math.min

/**
 * Filtering and addressing of a texture (rendering/textures rules 53 to 56).
 * Every texture lives in a layer of a shared texture array, so the shaders apply [flags] themselves and the layer around a smaller texture is filled by [addressing].
 */
data class TextureSampler(
    val linear: Boolean = false,
    val addressing: Addressing = Addressing.SPRITE,
) {
    val flags: Int get() = (if (linear) ShaderTextureIds.LINEAR else 0) or (if (addressing == Addressing.CLAMP) ShaderTextureIds.CLAMP else 0)

    /** A repeating [width] by [height] texture whose copies do not end at the edge of its [size] by [size] layer: wrapping the layer would not repeat the texture (rule 53). */
    fun wraps(width: Int, height: Int, size: Int) = addressing == Addressing.REPEAT && width <= size && height <= size && (size % width != 0 || size % height != 0)

    fun flags(width: Int, height: Int, size: Int) = if (wraps(width, height, size)) flags or ShaderTextureIds.WRAP else flags

    /**
     * The [size] by [size] layer holding [image] at its origin, the texels around it continued by the addressing, so layer-wide wrapping and filtering match the texture's own; a sprite only gets its edge texels repeated [padding] times.
     * Where they can not ([wraps]) the last texel holds the texture's width and height, two bytes each, and the shaders wrap at them.
     */
    fun fill(image: TextureBuffer, size: Int, padding: Int = 0): TextureBuffer {
        val width = image.size.x
        val height = image.size.y
        if (width > size || height > size) return image
        val filled = if (addressing == Addressing.SPRITE) Vec2i(min(size, width + padding), min(size, height + padding)) else Vec2i(size, size)
        if (filled == image.size) return image
        val layer = image.create(filled)
        for (y in 0 until filled.y) {
            val sourceY = if (addressing == Addressing.REPEAT) y % height else min(y, height - 1)
            for (x in 0 until filled.x) {
                val sourceX = if (addressing == Addressing.REPEAT) x % width else min(x, width - 1)
                layer.setRGBA(x, y, image.getR(sourceX, sourceY), image.getG(sourceX, sourceY), image.getB(sourceX, sourceY), image.getA(sourceX, sourceY))
            }
        }
        if (wraps(width, height, size)) layer.setRGBA(size - 1, size - 1, width shr 8, width and 0xFF, height shr 8, height and 0xFF)
        return layer
    }

    enum class Addressing {
        /** Atlas sprite: never sampled outside its rectangle and padding */
        SPRITE,
        REPEAT,
        CLAMP,
    }

    companion object {
        val SPRITE = TextureSampler()

        /** Rule 56: the GUI atlas uses nearest filtering and clamp-to-edge */
        val GUI = TextureSampler(addressing = Addressing.CLAMP)

        /** Rule 54: nearest filtering and repeat addressing, also for the missing image */
        val STANDALONE = TextureSampler(addressing = Addressing.REPEAT)

        /** Rule 53: `blur` gives linear filtering, `clamp` clamp-to-edge addressing, else nearest and repeat */
        fun of(texture: TextureSectionMeta) = TextureSampler(texture.blur, if (texture.clamp) Addressing.CLAMP else Addressing.REPEAT)
    }
}
