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


package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

class FirstPersonItemShader(native: NativeShader) : Shader(native), TextureShader, LightShader, GlintShader {
    override var textures: TextureManager by textureManager()
    var projection: Mat4f by uniform("uViewProjectionMatrix", Mat4f())
    var matrix: Mat4f by uniform("uMatrix", Mat4f())
    override val lightmap: LightmapBuffer by lightmap()

    /** The packed light index of the first-person pass, raised per vertex by its light emission (rendering/first-person-light 10.2). */
    var light by uniform("uLight", 0xFF, NativeShader::setUInt)
}
