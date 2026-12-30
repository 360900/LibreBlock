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

package org.libreblock.gui.rendering.map

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState

class WorldMapDrawer(
    val context: RenderContext,
    val atlas: MapDecorationsAtlas,
) {
    val shader: MapShader = context.system.shader.create(libreblock("map")) { MapShader(it) }
    private val meshes = MapMeshes(context, atlas)
    private var loaded = false

    fun postInit() {
        if (!loaded) {
            shader.load()
            loaded = true
        }
    }

    fun draw(
        matrix: Mat4f,
        viewProjection: Mat4f?,
        packedLight: Int,
        mapId: Int?,
        record: MapRecord?,
        frameOnly: Boolean,
        handBackground: Boolean,
    ) {
        if (!loaded) return
        val mapTexture = if (mapId != null && record != null) {
            val session = context.session ?: return
            val entry = session.world.maps.textures.extract(mapId, record)
            GpuMapTextureBackend.textureOf(entry)?.takeIf { it.state == DynamicTextureState.LOADED }
        } else null
        if (mapTexture == null && !handBackground) return // the texture is not uploaded yet: nothing to draw

        val map = meshes.get(mapId, record, mapTexture, frameOnly, handBackground)
        val savedCamPos = shader.cameraPosition
        try {
            context.system.reset(
                blending = true,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                sourceAlpha = BlendingFunctions.ONE,
                destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                depth = DepthFunctions.GREATER_OR_EQUAL,
                depthMask = true,
                faceCulling = true,
            )
            if (map.quads != null && context.packText?.draw(listOf(map.quads), null, matrix, packedLight, false, hand = viewProjection) == true) return
            shader.use()
            if (viewProjection != null) {
                shader.viewProjectionMatrix = viewProjection
                shader.cameraPosition = Vec3f.EMPTY
            } else {
                shader.viewProjectionMatrix = context.camera.matrix.viewProjectionMatrix
            }
            shader.matrix = matrix
            shader.tint = MapGeometry.lightColor(context.light.map.buffer, packedLight)
            map.mesh.draw()
        } finally {
            if (viewProjection != null) {
                shader.cameraPosition = savedCamPos
            }
        }
    }

    fun expire() = meshes.expire()

    fun unload() {
        if (loaded) {
            shader.unload()
            meshes.unload()
            loaded = false
        }
    }
}
