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

package org.libreblock.gui.rendering.skeletal.shader

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

class OutlineSkeletalShader(native: NativeShader, buffer: FloatUniformBuffer) : Shader(native), TextureShader, ViewProjectionShader {
    override var textures: TextureManager by textureManager()
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    var skeletalBuffer by uniform("uSkeletalBuffer", buffer)
    var color by uniform("uOutlineColor", ChatColors.WHITE.rgb())

    /** The shader id of a texture drawn in place of the mesh's own, or [LightmapSkeletalShader.NO_TEXTURE]; [textureScale] and [textureOffset] map the mesh's uv into it. */
    var texture by uniform("uTextureOverride", LightmapSkeletalShader.NO_TEXTURE, NativeShader::setUInt)
    var textureScale by uniform("uTextureScale", Vec2f(1.0f, 1.0f))
    var textureOffset by uniform("uTextureOffset", Vec2f(0.0f, 0.0f))

    init {
        native.defines["TRANSFORMS"] = SkeletalManager.MAX_TRANSFORMS
    }
}

/** Draws the depth of instances of a model, their transforms laid out as in [InstancedSkeletalShader]. */
class WaterMaskShader(native: NativeShader, buffer: FloatUniformBuffer) : Shader(native), ViewProjectionShader {
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    var skeletalBuffer by uniform("uSkeletalBuffer", buffer)
    var instanceSize by uniform("uInstanceSize", 1, NativeShader::setInt)

    init {
        native.defines["INSTANCED"] = ""
        native.defines["TRANSFORMS"] = SkeletalBatch.MATRICES
        native.defines["WATER_MASK"] = ""
    }
}
