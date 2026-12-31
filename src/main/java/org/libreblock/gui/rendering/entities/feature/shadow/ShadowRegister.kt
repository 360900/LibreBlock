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

package org.libreblock.gui.rendering.entities.feature.shadow

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.register.FeatureRegister
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder

/** The shadow texture and its shader, faded by world fog and layered with bias +1; all shadows of a frame are one mesh in submission order. */
class ShadowRegister(private val renderer: EntitiesRenderer) : FeatureRegister {
    val shader = renderer.context.system.shader.create(libreblock("entities/shadow"), ::ShadowShader)
    private lateinit var texture: Texture
    private var entries = ArrayList<FloatArray>()

    /** The submissions [mesh] was built from; a frame with the same ones keeps it. */
    private var built = ArrayList<FloatArray>()
    private var mesh: Mesh? = null
    private val batch = object : FeatureDrawable {
        override val layer get() = EntityLayer.Shadow
        override val sort get() = 0
        override val distance2 get() = 0.0
        override fun prepare() { mesh?.takeIf { it.state == MeshStates.PREPARING }?.load() }
        override fun draw() = drawBatch()
    }

    override fun init() {
        texture = renderer.context.textures.static.standalone(TEXTURE)
    }

    override fun postInit() {
        shader.load()
        renderer.context.textures.static.use(shader)
    }

    override fun update() = entries.clear()

    /** Adds the vertices of one entity's shadow; called by the collecting thread only. */
    fun submit(vertices: FloatArray) {
        entries += vertices
    }

    /** Builds this frame's mesh unless every shadow is the one of the last frame. */
    fun commit(drawer: EntityDrawer) {
        if (entries.isEmpty()) return replace(null)
        if (mesh == null || !entries.same(built)) {
            val floats = entries.sumOf { it.size }
            val builder = ShadowMeshBuilder(renderer, floats / (4 * ShadowFeature.ShadowMeshStruct.floats))
            for (vertices in entries) {
                for (start in vertices.indices step 4 * ShadowFeature.ShadowMeshStruct.floats) {
                    builder.data.add(vertices, start, 4 * ShadowFeature.ShadowMeshStruct.floats)
                    builder.addIndexQuad(false, true)
                }
            }
            replace(builder.bake())
        }
        drawer += batch
    }

    private fun List<FloatArray>.same(other: List<FloatArray>): Boolean {
        if (size != other.size) return false
        for (index in indices) if (this[index] !== other[index]) return false
        return true
    }

    private fun replace(next: Mesh?) {
        mesh?.let { old -> renderer.queue += { old.dispose() } }
        mesh = next
        built.clear()
        if (next == null) return
        val previous = built
        built = entries
        entries = previous
    }

    private fun drawBatch() {
        val mesh = mesh ?: return
        renderer.context.system.set(EntityLayer.Shadow.settings)
        if (texture.state != TextureStates.LOADED) return
        val effects = renderer.context.packEffects
        if (effects?.shadows(built, texture) == true) return
        if (!use()) return
        effects?.skipWorld(built.sumOf { it.size / 6 }, PackShaderFamilies.ENTITY.stride)
        mesh.draw()
    }

    override fun unload() {
        entries.clear()
        built.clear()
        mesh?.dispose()
        mesh = null
    }

    /** Binds the shader for this frame; false while the texture is not loaded. */
    fun use(): Boolean {
        if (texture.state != TextureStates.LOADED) return false
        val matrix = renderer.context.camera.matrix
        shader.use()
        shader.matrix = matrix.projectionMatrix * CameraUtil.layering(LAYERING) * matrix.viewMatrix
        val sampling = Sampling.of(texture.shaderId)
        shader.texture = sampling.handle
        shader.layer = sampling.layer.toFloat()
        shader.uvEnd = texture.renderData.transformUV(Vec2f(1.0f, 1.0f))
        return true
    }

    /** The texture handle (array and the texture's own sampler flags, texture.glsl) and layer the shader samples. */
    data class Sampling(val handle: Int, val layer: Int) {
        companion object {
            fun of(id: Int) = Sampling(ShaderTextureIds.handle(id), ShaderTextureIds.layer(id))
        }
    }

    private class ShadowMeshBuilder(renderer: EntitiesRenderer, quads: Int) : QuadMeshBuilder(renderer.context, ShadowFeature.ShadowMeshStruct, quads * 2)

    class ShadowShader(native: NativeShader) : Shader(native), TextureShader, FogShader {
        override var textures: TextureManager by textureManager()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
        var matrix by uniform("uMatrix", Mat4f())
        var texture by uniform("uTexture", 0, NativeShader::setUInt)
        var layer by uniform("uTextureLayer", 0.0f)
        var uvEnd by uniform("uUVEnd", Vec2f(1.0f, 1.0f))
    }

    companion object {
        const val LAYERING = 1.0f
        val TEXTURE = minecraft("misc/shadow").texture()
    }
}
