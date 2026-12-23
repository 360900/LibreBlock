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

package org.libreblock.gui.rendering.sky.clouds

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.protocol.network.session.play.PlaySession

/** Fast and fancy clouds from the cloud texture (rendering/sky, rules 21 to 27 and 39b). */
class CloudRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer {
    override val layers = LayerSettings()
    private val shader = context.system.shader.create(libreblock("sky/clouds")) { CloudShader(it) }
    private val profile = context.environment.profiles.rendering.sky.clouds
    var texture: CloudGrid.CloudTexture? = null
        private set

    private var key: Key? = null
    var mesh: Mesh? = null
        private set
    private var pending: MeshBuilder? = null
    private var unload: Mesh? = null
    private var origin = CloudGrid.Origin(0, 0, 0.0f, 0.0f)
    private var bottom = 0.0f
    private var color = EnvColor.TRANSPARENT

    private data class Key(val cellX: Int, val cellZ: Int, val relation: CloudGrid.Relation, val radius: Int, val fancy: Boolean)

    override fun registerLayers() {
        layers.register(CloudRenderLayer, shader, this::draw, skip = this::canSkip)
        layers.register(CloudTargetLayer, null, context.transparency::drawClouds, skip = this::canSkip, prepare = {
            context.transparency.clouds {
                if (!canSkip()) {
                    context.system.set(CloudRenderLayer.settings)
                    shader.use()
                    draw()
                }
            }
        })
    }

    override fun asyncInit(latch: AbstractLatch) = loadTexture()

    /** Drops the mesh and any mesh still being built, then reads the cloud texture again; the next frame builds the mesh from it, or none without a texture. Runs on the render thread. */
    fun reload() {
        unload()
        key = null
        loadTexture()
    }

    private fun loadTexture() {
        val buffer = context.environment.assets.getOrNull(minecraft("environment/clouds").texture())?.readTexture()
        texture = buffer?.let { CloudGrid.CloudTexture(it.size.x, it.size.y) { x, z -> it.getA(x, z) } }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    private fun canSkip() = mesh == null || !profile.enabled || color.a <= 0.0f

    override fun prepareDrawAsync() {
        val texture = this.texture ?: return
        val environment = session.world.environment
        val partial = environment.partial
        color = EnvColor.argb(environment[EnvironmentAttributes.CLOUD_COLOR, partial].argb())
        if (!profile.enabled || color.a <= 0.0f) return
        val camera = context.camera.view.view.eyePosition
        bottom = environment[EnvironmentAttributes.CLOUD_HEIGHT, partial]
        origin = CloudGrid.origin(camera.x, camera.z, session.world.time.age, partial, texture.width, texture.height)
        val key = Key(origin.cellX, origin.cellZ, CloudGrid.relation(bottom, camera.y), CloudGrid.radius(profile.range), !profile.flat)
        if (key == this.key || pending != null) return
        this.key = key
        pending = build(texture, key)
    }

    private fun build(texture: CloudGrid.CloudTexture, key: Key): MeshBuilder {
        val builder = object : MeshBuilder(context, CloudMeshStruct, PrimitiveTypes.TRIANGLE, 4096) {}
        val data = builder.data
        fun face(x: Int, z: Int, face: CloudGrid.Face, interior: Boolean, brightness: Float = face.brightness) {
            for (index in TRIANGLES) {
                val corner = face.corners[if (interior) 3 - index else index]
                data.add(x + corner[0], corner[1], z + corner[2], brightness)
            }
        }
        val offsets = CloudGrid.offsets(key.radius)
        for (index in 0 until offsets.size / 2) {
            val x = offsets[index * 2]
            val z = offsets[index * 2 + 1]
            val cell = texture[key.cellX + x, key.cellZ + z] ?: continue
            if (!key.fancy) {
                face(x, z, CloudGrid.Face.BOTTOM, false, CloudGrid.Face.TOP.brightness)
                continue
            }
            CloudGrid.faces(cell, x, z, key.relation) { face, interior -> face(x, z, face, interior) }
        }
        return builder
    }

    override fun unload() {
        unload?.unload()
        unload = null
        mesh?.unload()
        mesh = null
        pending?.drop()
        pending = null
    }

    override fun postPrepareDraw() {
        unload?.unload()
        unload = null
        val pending = this.pending ?: return
        this.pending = null
        unload = mesh
        mesh = if (pending.data.isEmpty) null.also { pending.drop() } else pending.bake().apply { load() }
    }

    private fun draw() {
        val mesh = this.mesh ?: return
        val camera = context.camera.view.view.eyePosition
        val offset = context.camera.offset.offset
        shader.camera = Vec3f((camera.x - offset.x).toFloat(), (camera.y - offset.y).toFloat(), (camera.z - offset.z).toFloat())
        shader.origin = Vec3f(-origin.offsetX, (bottom - camera.y).toFloat(), -origin.offsetZ)
        shader.color = Vec4f(color.r, color.g, color.b, color.a)
        shader.fogEnd = context.camera.fog.state.uniformCloudEnd
        if (key?.fancy == true) context.system.enable(RenderingCapabilities.FACE_CULLING) else context.system.disable(RenderingCapabilities.FACE_CULLING)
        mesh.draw()
    }

    private data class CloudMeshStruct(val position: Vec3f, val brightness: Float) {
        companion object : MeshStruct(CloudMeshStruct::class)
    }

    private object CloudRenderLayer : RenderLayer {
        override val settings = RenderSettings(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        override val priority get() = 2500
        override val transparency get() = LayerTransparency.CLASSIC
    }

    /** With improved transparency the clouds are drawn into their own target before the pass, which draws that target as one layer (rendering/sky rule 39b, rendering/terrain rule 101) */
    private object CloudTargetLayer : RenderLayer {
        override val settings = RenderSettings(faceCulling = false)
        override val priority get() = 2500
        override val transparency get() = LayerTransparency.IMPROVED
        override val oitPhase get() = RenderLayer.OitPhase.CLOUDS
    }

    companion object : RendererBuilder<CloudRenderer> {
        private val TRIANGLES = intArrayOf(0, 1, 2, 2, 3, 0)

        override fun build(context: RenderContext) = CloudRenderer(context.requireSession(), context)
    }
}
