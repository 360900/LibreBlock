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

package org.libreblock.gui.rendering.system.base.texture.shader

/**
 * Layout of a shader texture id, mirrored in texture.glsl and animation.glsl:
 * texture array (bits 27 to 31), uncut surface (bit 26), GUI end cube effect (bits 24 and 25), item cutout (bit 23), layer (bits 12 to 22), single mip level (bit 11), own edge wrapping (bit 10), GUI blend mode (bits 7 and 8), sampler flags (bits 5 and 6), glint mode (bits 0 to 4).
 */
object ShaderTextureIds {
    const val ARRAY_SHIFT = 27
    const val LAYER_SHIFT = 12
    const val LAYER_MASK = 0x7FF

    /** Number of texture arrays an id can address, the size limit of the shaders' uTextures array */
    const val MAX_ARRAYS = 1 shl (Int.SIZE_BITS - ARRAY_SHIFT)

    /** Layers per array; keeps the float exponent of an id clear of infinity and NaN when it travels as a vertex attribute */
    const val MAX_LAYERS = 1 shl 11

    const val GLINT_MASK = (1 shl 5) - 1
    const val LINEAR = 1 shl 5
    const val CLAMP = 1 shl 6
    const val SAMPLER_MASK = LINEAR or CLAMP

    /** A repeating texture smaller than its layer whose copies do not end at the layer's edge: the shaders wrap it at its own size (TextureSampler.wraps) */
    const val WRAP = 1 shl 10

    /** A texture with only level 0, such as a standalone one: the shaders never sample the array's other levels of its layer */
    const val SINGLE_LEVEL = 1 shl 11

    /** An item layer: the shaders discard its texels with alpha below 0.1, as the world item shader does */
    const val CUTOUT = 1 shl 23

    /** A surface without alpha cutout ([TextureSurface]); together with [CUTOUT] its alpha is ignored. Not part of [HANDLE_MASK], as the exponent of an id holding all bits would be that of NaN */
    const val UNCUT = 1 shl 26
    const val HANDLE_MASK = SAMPLER_MASK or WRAP or SINGLE_LEVEL or CUTOUT

    const val BLEND_SHIFT = 7
    const val BLEND_MASK = 3 shl BLEND_SHIFT

    /** A GUI quad that takes its colour from the tint and only its alpha from the texture */
    const val FLAT = 1 shl 9

    /** A GUI quad drawn with the end portal or end gateway layers instead of its texture */
    const val END_PORTAL = 1 shl 24
    const val END_GATEWAY = 1 shl 25

    fun of(array: Int, layer: Int, flags: Int = 0): Int {
        require(array in 0 until MAX_ARRAYS) { "Texture array $array out of range" }
        require(layer in 0 until MAX_LAYERS) { "Texture layer $layer out of range" }
        return (array shl ARRAY_SHIFT) or (layer shl LAYER_SHIFT) or (flags and HANDLE_MASK)
    }

    fun array(id: Int) = id ushr ARRAY_SHIFT
    fun layer(id: Int) = (id ushr LAYER_SHIFT) and LAYER_MASK
    fun flags(id: Int) = id and SAMPLER_MASK

    /** The texture handle of texture.glsl: array (bits 0 to 4), sampler flags and own edge wrapping, as animation.glsl extracts it */
    fun handle(id: Int) = array(id) or (id and HANDLE_MASK)
}
