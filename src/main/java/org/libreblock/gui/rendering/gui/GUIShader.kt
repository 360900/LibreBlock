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

package org.libreblock.gui.rendering.gui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.entities.shader.EndLayerShader
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds

class GUIShader(
    native: NativeShader,
    val basic: Boolean = false,
) : Shader(native), TextureShader, GlintShader, EndLayerShader {
    var singleArray = false
        private set

    init {
        if (basic) {
            useSingleArray()
            native.defines["GUI_BASIC"] = ""
            native.optionalUniforms = true
        }
    }

    internal fun useSingleArray() {
        singleArray = true
        native.defines["SINGLE_TEXTURE"] = ""
    }

    override var textures: TextureManager by uniform("uTextures", native.context.textures) { _, name, manager ->
        if (!singleArray) manager.use(this, name)
    }
    var textureUnit by uniform("uImage", 0) { shader, name, unit ->
        if (singleArray) shader.setTexture(name, unit)
    }
    /** The texture units of the glyph pages, as a mask of their bits */
    var fontArrays by uniform("uFontArrays", 0, NativeShader::setUInt)
    override var sky by uniform("uSkyTexture", 0) { shader, name, id ->
        shader.setUInt(name, id)
        if (singleArray) shader.setTexture("uPortalSkySampler", ShaderTextureIds.array(id))
    }
    override var skyUVEnd by uniform("uSkyUVEnd", Vec2f(1.0f, 1.0f))
    override var portal by uniform("uPortalTexture", 0) { shader, name, id ->
        shader.setUInt(name, id)
        if (singleArray) shader.setTexture("uPortalSampler", ShaderTextureIds.array(id))
    }
    override var portalUVEnd by uniform("uPortalUVEnd", Vec2f(1.0f, 1.0f))
    override var time by uniform("uTime", 0.0f)
    var colors by uniform("uColors", EndCubeRenderer.COLORS) { native, name, value -> value.forEachIndexed { index, color -> native["$name[$index]"] = color } }
}
