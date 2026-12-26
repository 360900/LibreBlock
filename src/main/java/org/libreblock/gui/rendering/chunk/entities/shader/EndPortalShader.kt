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
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.CameraPositionShader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds

/** End portal and end gateway surfaces: unlit, sampled in screen space from the sky and portal textures. */
class EndPortalShader(native: NativeShader) : Shader(native), ViewProjectionShader, FogShader, CameraPositionShader, EndLayerShader {
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    override var cameraPosition: Vec3f by cameraPosition()
    override var fog: FogManager by fog()
    var matrix: Mat4f by uniform("uMatrix", Mat4f())
    override var sky by uniform("uSkyTexture", 0) { shader, name, id ->
        shader.setUInt(name, id)
        shader.setTexture("uPortalSkySampler", ShaderTextureIds.array(id))
    }
    override var skyUVEnd by uniform("uSkyUVEnd", Vec2f(1.0f, 1.0f))
    override var portal by uniform("uPortalTexture", 0) { shader, name, id ->
        shader.setUInt(name, id)
        shader.setTexture("uPortalSampler", ShaderTextureIds.array(id))
    }
    override var portalUVEnd by uniform("uPortalUVEnd", Vec2f(1.0f, 1.0f))
    override var time by uniform("uTime", 0.0f)
    var layers by uniform("uLayers", EndCubeRenderer.PORTAL_LAYERS, NativeShader::setInt)
    var colors by uniform("uColors", EndCubeRenderer.COLORS) { native, name, value -> value.forEachIndexed { index, color -> native["$name[$index]"] = color } }
}
