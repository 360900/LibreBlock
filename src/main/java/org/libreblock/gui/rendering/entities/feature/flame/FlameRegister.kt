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
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.register.FeatureRegister
import org.libreblock.gui.rendering.entities.model.code.EntityFlames
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV

/** rendering/entity-flames: the two fire sprites, the flame shader and the frame's flame batch (statement 17). */
class FlameRegister(private val renderer: EntitiesRenderer) : FeatureRegister {
    val shader = renderer.context.system.shader.create(libreblock("entities/flame"), ::FlameShader)
    val batch = EntityFlames.Batch()
    private lateinit var sprites: List<Texture>
    private val lock = Lock.lock()
    private val entries = ArrayList<Entry>()
    private var mesh: Mesh? = null
    private val batchFeature = object : FeatureDrawable {
        override val layer get() = EntityLayer.Opaque
        override val priority get() = 1
        override val sort get() = 0
        override val distance2 get() = 0.0
        override fun prepare() { mesh?.takeIf { it.state == MeshStates.PREPARING }?.load() }
        override fun draw() = drawBatch()
    }

    private data class Entry(val matrix: Mat4f, val tint: RGBColor, val count: Int)

    override fun init() {
        sprites = EntityFlames.SPRITES.map { renderer.context.textures.static.sprite(TextureAtlasType.BLOCKS, it, file = it.texture()) }
    }

    override fun postInit() {
        shader.load()
    }

    override fun update() {
        batch.clear()
        lock.locked { entries.clear() }
    }

    fun submit(matrix: Mat4f, tint: RGBColor, count: Int) = lock.locked {
        entries += Entry(matrix, tint, count)
    }

    /** Builds and submits this frame's single flame batch in submission order. */
    fun commit(drawer: EntityDrawer) {
        val entries = lock.locked { entries.toList() }
        if (entries.isEmpty() || sprites.any { it.state != TextureStates.LOADED }) return
        val total = entries.sumOf { it.count }
        if (total == 0) return
        val builder = FlameMeshBuilder(this, total)
        for (entry in entries) {
            val color = entry.tint.rgb and 0xFFFFFF
            for (quad in EntityFlames.quads(entry.count)) {
                val sprite = sprites[quad.sprite]
                for (vertex in EntityFlames.vertices(quad)) {
                    val point = EntityFlames.transform(entry.matrix, vertex)
                    val uv = sprite.transformUV(if (vertex.highU) 1.0f else 0.0f, if (vertex.highV) 1.0f else 0.0f)
                    builder.data.add(point.x, point.y, point.z, uv.raw, sprite.shaderId.buffer(), color.buffer())
                }
                builder.addIndexQuad(false, true)
            }
        }
        val next = builder.bake()
        mesh?.let { old -> renderer.queue += { old.dispose() } }
        mesh = next
        drawer += batchFeature
    }

    fun drawBatch() {
        val mesh = mesh ?: return
        val context = renderer.context
        context.system.set(SETTINGS)
        shader.use()
        mesh.draw()
    }

    override fun unload() {
        lock.locked { entries.clear() }
        batch.clear()
        mesh?.dispose()
        mesh = null
    }

    private class FlameMeshBuilder(register: FlameRegister, quads: Int) : QuadMeshBuilder(register.renderer.context, FlameMeshStruct, quads * 4)

    data class FlameMeshStruct(
        val position: Vec3f,
        val uv: PackedUV,
        val texture: ShaderTexture,
        val tint: RGBColor,
    ) {
        companion object : MeshStruct(FlameMeshStruct::class)
    }

    class FlameShader(native: NativeShader) : Shader(native), TextureShader, ViewProjectionShader, FogShader {
        override var textures: TextureManager by textureManager()
        override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
    }

    private companion object {
        /** Opaque entity cutout with back faces culled. */
        val SETTINGS = EntityLayer.Opaque.settings.copy(faceCulling = true)
    }
}
