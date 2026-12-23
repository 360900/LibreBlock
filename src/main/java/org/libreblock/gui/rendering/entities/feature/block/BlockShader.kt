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

package org.libreblock.gui.rendering.entities.feature.block

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.entities.feature.item.ItemShader.Companion.lights
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.TintedShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

open class BlockShader(
    native: NativeShader,
) : Shader(native), TextureShader, ViewProjectionShader, FogShader, TintedShader, GlintShader {
    override var textures: TextureManager by textureManager()
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    override var cameraPosition: Vec3f by cameraPosition()
    override var fog: FogManager by fog()
    var matrix: Mat4f by uniform("uMatrix", Mat4f())
    override var tint by uniform("uTintColor", ChatColors.WHITE.rgb())
    var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))
    var cutout by uniform("uAlphaCutout", 0.0f)
    var lights by lights()
}

class MovingBlockShader(native: NativeShader) : BlockShader(native), LightShader {
    init {
        native.defines["MOVING_BLOCK"] = ""
        native.optionalUniforms = true
    }

    override val lightmap: LightmapBuffer by lightmap()
}
