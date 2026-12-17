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
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.entities.feature.item.ItemShader
import org.libreblock.gui.rendering.entities.feature.item.ItemShader.Companion.lights
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

/** The matrix places vertices on world axes around the eye, so the fog position is their offset from the eye (other/gaps-5 statement 26). */
class FirstPersonItemShader(native: NativeShader) : Shader(native), TextureShader, LightShader, GlintShader, FogShader {
    init {
        native.defines["FOG_HAND"] = ""
        ItemShader.defines(native)
    }

    override var textures: TextureManager by textureManager()
    var projection: Mat4f by uniform("uViewProjectionMatrix", Mat4f())
    var matrix: Mat4f by uniform("uMatrix", Mat4f())
    var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))
    override val lightmap: LightmapBuffer by lightmap()
    override var fog: FogManager by fog()
    override var cameraPosition: Vec3f
        get() = Vec3f.EMPTY
        set(value) = Unit

    /** The packed light index of the first-person pass, raised per vertex by its light emission (rendering/first-person-light 10.2). */
    var light by uniform("uLight", 0xFF, NativeShader::setUInt)
    var lights by lights()

    /** Whether the shader shades the faces; legacy meshes bake their shade. */
    var diffuse by uniform("uDiffuse", true)
}
