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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.TintedShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

/** Fogged by the offset from the eye on world axes, not by a world position (other/gaps-5 statement 26). */
class ArmShader(native: NativeShader) : Shader(native), TintedShader, TextureShader, FogShader {
    override var textures: TextureManager by textureManager()
    var texture by uniform("uTexture", 0x00, NativeShader::setUInt)
    override var tint by uniform("uTintColor", ChatColors.WHITE.rgb())
    var skinParts by uniform("uSkinParts", 0xFF, NativeShader::setUInt)
    var transform by uniform("uTransform", Mat4f.EMPTY)
    var fogTransform by uniform("uFogTransform", Mat4f.EMPTY)
    var lights by uniform("uLightDirections", CardinalLights.LEVEL) { native, _, value -> native["uLight0Direction"] = value.light0; native["uLight1Direction"] = value.light1 }
    override var fog: FogManager by fog()
    override var cameraPosition: Vec3f
        get() = Vec3f.EMPTY
        set(value) = Unit
}
