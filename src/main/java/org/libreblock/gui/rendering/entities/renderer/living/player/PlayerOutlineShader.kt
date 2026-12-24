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

package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

/** The glowing outline of a player mesh: only the shown parts, cut out by the textures they draw with. */
class PlayerOutlineShader(native: NativeShader, buffer: FloatUniformBuffer) : Shader(native), TextureShader, ViewProjectionShader {
    override var textures: TextureManager by textureManager()
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    var skeletalBuffer by uniform("uSkeletalBuffer", buffer)
    var color by uniform("uOutlineColor", ChatColors.WHITE.rgb())
    var texture by uniform("uIndexLayer", 0x00, NativeShader::setUInt)
    var cape by uniform("uCapeLayer", 0x00, NativeShader::setUInt)
    var skinParts by uniform("uSkinParts", 0xFF, NativeShader::setUInt)

    init {
        native.defines["TRANSFORMS"] = SkeletalManager.MAX_TRANSFORMS
    }
}
