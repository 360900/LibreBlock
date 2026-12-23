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


package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.entities.feature.item.ItemShader
import org.libreblock.gui.rendering.entities.feature.item.ItemShader.Companion.lights
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.TintedShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

class HeldItemShader(native: NativeShader) : Shader(native), TextureShader, TintedShader, GlintShader {
    init {
        ItemShader.defines(native)
    }

    override var textures: TextureManager by textureManager()
    var projection: Mat4f by uniform("uViewProjectionMatrix", Mat4f())
    var matrix: Mat4f by uniform("uMatrix", Mat4f())
    var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))
    override var tint by uniform("uTintColor", ChatColors.WHITE.rgb())
    var lights by lights()
    var diffuse by uniform("uDiffuse", true)
}
