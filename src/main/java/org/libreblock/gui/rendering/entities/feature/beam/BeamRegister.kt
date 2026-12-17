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

package org.libreblock.gui.rendering.entities.feature.beam

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.register.FeatureRegister
import org.libreblock.gui.rendering.entities.model.code.EntityModels
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.textures.TextureUtil.texture

/** The textured entity beams (rendering/entity-models behaviors 85, 103 and 105) and the dragon's death rays (behavior 103, rendering/shaders-core rule 35). */
class BeamRegister(private val renderer: EntitiesRenderer) : FeatureRegister {
    val shader = renderer.context.system.shader.create(libreblock("entities/beam"), ::BeamShader)
    val rays = renderer.context.system.shader.create(libreblock("entities/rays"), ::RaysShader)

    override fun init() {
        for (texture in TEXTURES) renderer.context.textures.static.create(texture)
    }

    override fun postInit() {
        shader.load()
        rays.load()
    }

    class BeamShader(native: NativeShader) : Shader(native), TextureShader, ViewProjectionShader, FogShader {
        override var textures: TextureManager by textureManager()
        override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
        var texture by uniform("uTexture", 0, NativeShader::setUInt)
        var uvEnd by uniform("uUVEnd", Vec2f(1.0f, 1.0f))
        var light by uniform("uLightColor", ChatColors.WHITE.rgb())
        var perFace by uniform("uPerFace", 0, NativeShader::setUInt)
        var lights by uniform("uLightDirections", CardinalLights.LEVEL) { native, _, value -> native["uLight0Direction"] = value.light0; native["uLight1Direction"] = value.light1 }
    }

    class RaysShader(native: NativeShader) : Shader(native), ViewProjectionShader, FogShader {
        override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
        var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))
    }

    companion object {
        val CRYSTAL = EntityModels.texture("end_crystal/end_crystal_beam").texture()
        val GUARDIAN = EntityModels.texture("guardian/guardian_beam").texture()
        private val TEXTURES = listOf(CRYSTAL, GUARDIAN)
    }
}
