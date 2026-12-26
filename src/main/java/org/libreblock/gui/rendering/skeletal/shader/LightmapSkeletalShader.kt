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

package org.libreblock.gui.rendering.skeletal.shader

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.TintedShader
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.data.text.formatting.color.ChatColors

/** The uniforms that all instances of an instanced draw share. */
abstract class AbstractLightmapSkeletalShader(native: NativeShader, buffer: FloatUniformBuffer) : BaseSkeletalShader(native, buffer), LightShader, GlintShader {
    var cutout by uniform("uAlphaCutout", CUTOUT)

    /** The glint mode bits of [org.libreblock.gui.rendering.glint.ItemGlint] of the draw. */
    var glint by uniform("uGlint", 0, NativeShader::setUInt)
    var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))

    /** The shader id of a texture drawn in place of the mesh's own, or [NO_TEXTURE]; [textureScale] and [textureOffset] map the mesh's uv into it. */
    var texture by uniform("uTextureOverride", NO_TEXTURE, NativeShader::setUInt)
    var textureScale by uniform("uTextureScale", Vec2f(1.0f, 1.0f))
    var textureOffset by uniform("uTextureOffset", Vec2f(0.0f, 0.0f))

    /** The texture matrix of rendering/shaders-core rule 19 in the coordinates of the mesh's layer, and whether the draw has cardinal lighting (rule 27). */
    var textureMatrix by uniform("uTextureMatrix", Mat4f())
    var cardinalLight by uniform("uCardinalLight", true)

    /** Whether back faces are lit by the reversed normal, as the per-face lit materials are; the default-lit ones light both sides by the normal. */
    var perFaceLight by uniform("uPerFaceLight", true)
    override val lightmap: LightmapBuffer by lightmap()

    companion object {
        const val NO_TEXTURE = -1
        const val CUTOUT = 0.1f
    }
}

class LightmapSkeletalShader(native: NativeShader, buffer: FloatUniformBuffer) : AbstractLightmapSkeletalShader(native, buffer), TintedShader {
    var light by uniform("uLight", 0xFF, NativeShader::setUInt) // TODO: LightLevel
    override var tint by uniform("uTintColor", ChatColors.WHITE.rgb())
    var alpha by uniform("uTintAlpha", 1.0f)
    var overlay by uniform("uOverlay", OverlayTexture.color())
    var dissolve by uniform("uDissolve", NO_TEXTURE, NativeShader::setUInt)
    var dissolveScale by uniform("uDissolveScale", Vec2f(1.0f, 1.0f))

    companion object {
        const val NO_TEXTURE = AbstractLightmapSkeletalShader.NO_TEXTURE
        const val CUTOUT = AbstractLightmapSkeletalShader.CUTOUT
    }
}

/** Draws many instances of a model, each with its light, tint, overlay and transforms in the buffer ([SkeletalBatch]). */
class InstancedSkeletalShader(native: NativeShader, buffer: FloatUniformBuffer, single: Boolean = false) : AbstractLightmapSkeletalShader(native, buffer) {
    var instanceSize by uniform("uInstanceSize", 1, NativeShader::setInt)
    init {
        if (single) {
            native.defines["SINGLE_TEXTURE"] = ""
            native.defines["NO_GLINT"] = ""
            native.optionalUniforms = true
        }
        native.defines["INSTANCED"] = ""
        native.defines["TRANSFORMS"] = SkeletalBatch.MATRICES
    }
}
