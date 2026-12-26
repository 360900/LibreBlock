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
package org.libreblock.gui.rendering.chunk.entities.shader

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.shader.ShaderManagement
import org.libreblock.gui.rendering.system.base.texture.TextureManager

/** Sign glyphs: lightmapped chunk vertices with plain world text fog. */
class SignTextShader(shaders: ShaderManagement) : Shader(shaders.create(vertex = VERTEX, fragment = FRAGMENT)), TextureShader, LightShader, ViewProjectionShader, FogShader {
    override var textures: TextureManager by textureManager()
    override val lightmap: LightmapBuffer by lightmap()
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    override var cameraPosition: Vec3f by cameraPosition()
    override var fog: FogManager by fog()
    var origin: Vec3f by uniform("uSignOrigin", Vec3f.EMPTY)
    private val fogged = uniform("uFogged", 1, NativeShader::setUInt)

    init {
        native.defines[ORIGIN_DEFINE] = ""
    }

    companion object {
        internal const val ORIGIN_DEFINE = "SIGN_TEXT_ORIGIN"
        val VERTEX = libreblock("chunk.vsh")
        val FRAGMENT = libreblock("entities/features/text.fsh")
    }
}
