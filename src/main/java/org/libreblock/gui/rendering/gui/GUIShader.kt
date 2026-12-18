/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui

import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

class GUIShader(
    native: NativeShader,
) : Shader(native), TextureShader, GlintShader {
    override var textures: TextureManager by textureManager()
    /** The texture units of the glyph pages, as a mask of their bits */
    var fontArrays by uniform("uFontArrays", 0, NativeShader::setUInt)
}
