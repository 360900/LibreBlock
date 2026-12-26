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

package org.libreblock.gui.rendering.chunk.shader

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

/** The terrain shader (rendering/shaders-core statement 25), which decodes the vertices of [TerrainUniforms] draws from their texel buffers; [sampling] layers sample through the terrain sampler (rendering/terrain rule 28). */
sealed class TerrainShader(native: NativeShader, val sampling: Boolean) : Shader(native), LightShader, FogShader {
    override val terrainFog get() = true
    override val lightmap: LightmapBuffer by lightmap()
    override var cameraPosition: Vec3f by cameraPosition()
    override var fog: FogManager by fog()
    private val buffer = uniform(BUFFER, Unit) { native, name, _ -> native.setTexture(name, native.context.system.textureUnits.texelBuffer) }
    private val sections = uniform(SECTIONS, Unit) { native, name, _ -> native.setTexture(name, native.context.system.textureUnits.sectionBuffer) }
    var sectionBase by uniform(SECTION_BASE, 0) { native, name, value -> native.setInt(name, value) }
    private val filtering = if (sampling) uniform("uUseRGSS", false) { native, name, value -> native.setBoolean(name, value) } else null

    var rgss: Boolean
        get() = filtering?.getValue(this, ::rgss) == true
        set(value) {
            filtering?.setValue(this, ::rgss, value)
        }

    class Multi(native: NativeShader, sampling: Boolean = true) : TerrainShader(native, sampling), TextureShader {
        override var textures: TextureManager by textureManager()
    }

    class Single(native: NativeShader) : TerrainShader(native, true) {
        var textureUnit by uniform("uImage", 0, NativeShader::setTexture)

        init {
            native.defines["SINGLE_TEXTURE"] = ""
        }
    }

    companion object {
        const val BUFFER = "uTerrainBuffer"
        const val TERRAIN = "uTerrain"
        const val SECTIONS = "uSectionBuffer"
        const val SECTION_BASE = "uSectionBase"
    }
}
