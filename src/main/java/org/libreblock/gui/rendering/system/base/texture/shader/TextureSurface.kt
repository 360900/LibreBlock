/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.texture.shader

/** How the alpha of a drawn texture acts: as the drawing shader handles it, blended without cutout, or not at all. */
enum class TextureSurface(val flags: Int) {
    DEFAULT(0),
    BLENDED(ShaderTextureIds.UNCUT),
    OPAQUE(ShaderTextureIds.UNCUT or ShaderTextureIds.CUTOUT),
    ;

    fun texture(texture: ShaderTexture): ShaderTexture = if (this == DEFAULT) texture else Texture(texture, this)

    class Texture(val texture: ShaderTexture, val surface: TextureSurface) : ShaderTexture by texture {
        override val shaderId get() = texture.shaderId or surface.flags
    }
}
