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

package org.libreblock.gui.rendering.chunk.border.world

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds

class WorldBorderShader(
    native: NativeShader,
) : Shader(native), ViewProjectionShader {
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()

    var tint by uniform("uTintColor", Vec4f(0.0f, 0.0f, 0.0f, 0.0f))
    var offset by uniform("uOffset", Vec3f(0.0f, 0.0f, 0.0f))

    var texture by uniform("uTexture", 0) { shader, name, id ->
        shader.setUInt(name, id)
        shader.setTexture("uImage", ShaderTextureIds.array(id))
    }
    var textureOffset by uniform("uTextureOffset", 0.0f)
    var uvEnd by uniform("uUVEnd", Vec2f(1.0f, 1.0f))
    var textureSize by uniform("uTextureSize", Vec2f(1.0f, 1.0f))
    var maxLevel by uniform("uMaxLevel", 0, NativeShader::setInt)

    init {
        native.defines["SINGLE_TEXTURE"] = ""
    }
}
