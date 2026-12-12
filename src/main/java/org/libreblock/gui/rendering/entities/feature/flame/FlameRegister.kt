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

package org.libreblock.gui.rendering.entities.feature.flame

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.register.FeatureRegister
import org.libreblock.gui.rendering.entities.model.code.EntityFlames
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.TintedShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV

/** rendering/entity-flames: the two fire sprites, the flame shader and the frame's flame batch (statement 17). */
class FlameRegister(private val renderer: EntitiesRenderer) : FeatureRegister {
    val shader = renderer.context.system.shader.create(libreblock("entities/flame"), ::FlameShader)
    val batch = EntityFlames.Batch()
    private lateinit var sprites: List<Texture>

    override fun init() {
        sprites = EntityFlames.SPRITES.map { renderer.context.textures.static.create(it.texture()) }
    }

    override fun postInit() {
        shader.load()
    }

    override fun update() = batch.clear()

    /** The [count] quads of statements 7 and 8 in local units, or null while a sprite is not loaded. */
    fun mesh(count: Int): Mesh? {
        if (sprites.any { it.state != TextureStates.LOADED }) return null
        val mesh = FlameMeshBuilder(this, count)
        for (quad in EntityFlames.quads(count)) {
            val sprite = sprites[quad.sprite]
            for (vertex in EntityFlames.vertices(quad)) {
                val uv = sprite.transformUV(if (vertex.highU) 1.0f else 0.0f, if (vertex.highV) 1.0f else 0.0f)
                mesh.data.add(vertex.x, vertex.y, vertex.z, uv.raw, sprite.shaderId.buffer())
            }
            mesh.addIndexQuad(false, true)
        }
        return mesh.bake()
    }

    private class FlameMeshBuilder(register: FlameRegister, quads: Int) : QuadMeshBuilder(register.renderer.context, FlameMeshStruct, quads * 4)

    data class FlameMeshStruct(
        val position: Vec3f,
        val uv: PackedUV,
        val texture: ShaderTexture,
    ) {
        companion object : MeshStruct(FlameMeshStruct::class)
    }

    class FlameShader(native: NativeShader) : Shader(native), TextureShader, ViewProjectionShader, FogShader, TintedShader {
        override var textures: TextureManager by textureManager()
        override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
        var matrix: Mat4f by uniform("uMatrix", Mat4f())
        override var tint by uniform("uTintColor", ChatColors.WHITE.rgb())
    }
}
