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

package org.libreblock.gui.rendering.gui.mesh

import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds

/**
 * Blending of a GUI quad. The mode travels in the quad's texture id, so it survives element caches and clipping, and a [GuiMesh] draws each run of quads with its own blend function.
 * The destination alpha of the composited GUI layer is kept by [INVERT] and [ADD].
 */
enum class GuiBlend(
    val sourceRGB: BlendingFunctions,
    val destinationRGB: BlendingFunctions,
    val sourceAlpha: BlendingFunctions,
    val destinationAlpha: BlendingFunctions,
) {
    NORMAL(BlendingFunctions.SOURCE_ALPHA, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, BlendingFunctions.ONE, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA),

    /** A white quad turns the destination colour into 1 − destination */
    INVERT(BlendingFunctions.ONE_MINUS_DESTINATION_COLOR, BlendingFunctions.ONE_MINUS_SOURCE_COLOR, BlendingFunctions.ZERO, BlendingFunctions.ONE),

    /** The source colour is added to the destination and clamped */
    ADD(BlendingFunctions.SOURCE_ALPHA, BlendingFunctions.ONE, BlendingFunctions.ZERO, BlendingFunctions.ONE),

    /** Opaque rendering: the source replaces the destination (no blending). */
    OPAQUE(BlendingFunctions.ONE, BlendingFunctions.ZERO, BlendingFunctions.ONE, BlendingFunctions.ZERO),

    PREMULTIPLIED(BlendingFunctions.ONE, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, BlendingFunctions.ONE, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA),
    ;

    fun apply(system: RenderSystem) = system.setBlendFunction(sourceRGB, destinationRGB, sourceAlpha, destinationAlpha)

    fun texture(texture: ShaderTexture): ShaderTexture = if (this == NORMAL) texture else Texture(texture, this)

    /** [texture] as an item layer, whose texels with alpha below 0.1 are discarded. */
    class Cutout(val texture: ShaderTexture) : ShaderTexture by texture {
        override val shaderId get() = texture.shaderId or ShaderTextureIds.CUTOUT
    }

    /** [texture] replaced by the end portal or end gateway layers, whose textures the GUI shader holds. */
    class EndCube(val texture: ShaderTexture, val effect: EndCubeEffect) : ShaderTexture by texture {
        override val shaderId get() = texture.shaderId or if (effect.gateway) ShaderTextureIds.END_GATEWAY else ShaderTextureIds.END_PORTAL
    }

    private class Texture(val texture: ShaderTexture, val blend: GuiBlend) : ShaderTexture by texture {
        override val shaderId: Int
            get() = if (blend == PREMULTIPLIED) {
                (texture.shaderId and STYLE_MASK.inv()) or STYLE_MASK
            } else {
                (texture.shaderId and ShaderTextureIds.BLEND_MASK.inv()) or (blend.ordinal shl ShaderTextureIds.BLEND_SHIFT)
            }
    }

    companion object {
        // A flat quad with both blend bits set represents a premultiplied image.
        private const val STYLE_MASK = ShaderTextureIds.BLEND_MASK or ShaderTextureIds.FLAT

        /** [texture] as a mask: the quad is drawn in its tint colour with the texture's alpha. */
        fun flat(texture: ShaderTexture): ShaderTexture = object : ShaderTexture by texture {
            override val shaderId get() = texture.shaderId or ShaderTextureIds.FLAT
        }

        fun of(shaderId: Int): GuiBlend {
            if (shaderId and STYLE_MASK == STYLE_MASK) return PREMULTIPLIED
            return entries[(shaderId and ShaderTextureIds.BLEND_MASK) ushr ShaderTextureIds.BLEND_SHIFT]
        }
    }
}
