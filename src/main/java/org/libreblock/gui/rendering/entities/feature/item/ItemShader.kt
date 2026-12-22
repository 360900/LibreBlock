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


package org.libreblock.gui.rendering.entities.feature.item

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

/** World item meshes: the packed light raised by each quad's light emission, the item alpha cutout and the level diffuse lighting. */
class ItemShader(native: NativeShader) : Shader(native), TextureShader, ViewProjectionShader, FogShader, LightShader, GlintShader {
    init {
        defines(native)
    }

    override var textures: TextureManager by textureManager()
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    override var cameraPosition: Vec3f by cameraPosition()
    override var fog: FogManager by fog()
    override val lightmap: LightmapBuffer by lightmap()
    var matrix: Mat4f by uniform("uMatrix", Mat4f())
    var light by uniform("uLight", 0xFF, NativeShader::setUInt)
    var lights by lights()
    var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))

    /** Whether the shader shades the faces; legacy meshes bake their shade. */
    var diffuse by uniform("uDiffuse", true)

    companion object {
        fun defines(native: NativeShader) {
            native.defines["ALPHA_CUTOUT"] = "${ItemGlint.ALPHA_CUTOUT}f"
            native.defines["ITEM_DIFFUSE"] = ""
        }

        fun Shader.lights() = uniform("uLightDirections", CardinalLights.LEVEL) { native, _, value -> native["uLight0Direction"] = value.light0; native["uLight1Direction"] = value.light1 }
    }
}
