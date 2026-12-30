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
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.pack.PackBytes
import org.libreblock.gui.rendering.shader.pack.world.PackSky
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
import kotlin.math.abs

/** Fast and fancy clouds from the cloud texture with LibreBlock's own movement, distance and layer settings. */
class CloudRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer {
    override val layers = LayerSettings()
    private val shader = context.system.shader.create(libreblock("sky/clouds")) { CloudShader(it) }
    private val profile = context.environment.profiles.rendering.sky.clouds
    var texture: CloudGrid.CloudTexture? = null
        private set

    /** The layers, bottom to top; replaced as a whole, since frames are prepared off the render thread. */
    @Volatile
    var stack: List<Layer> = listOf(Layer(0))
        private set
    private var removed: List<Layer> = emptyList()

    /** Whether no mesh was built since the join: the frames wait for every mesh but the first, whose code is cold and which the join screen still covers */
    private var joining = false

    /** The mesh of the lowest layer */
    val mesh: Mesh? get() = stack.firstOrNull()?.mesh
    private var color = EnvColor.TRANSPARENT

    /** The game time the clouds are drawn at, kept while they do not move */
    private var time = 0L
    private var partial = 0.0f

    class Layer(val index: Int) {
        var key: Key? = null
        var mesh: Mesh? = null
        var pending: MeshBuilder? = null
        var building: Building? = null
        private var unload: Mesh? = null
        var origin = CloudGrid.Origin(0, 0, 0.0f, 0.0f)
        var bottom = 0.0f
        private var faces: Pair<Key, PackBytes>? = null

        /** The faces of the mesh for the shaders of a resource pack */
        fun faces(texture: CloudGrid.CloudTexture, key: Key): PackBytes {
            faces?.let { if (it.first == key) return it.second }
            return PackSky.faces(texture, key.cellX, key.cellZ, key.radius, key.relation, key.fancy).also { faces = Pair(key, it) }
        }

        fun swap() {
            unload?.unload()
            unload = null
            val pending = this.pending ?: return
            this.pending = null
            unload = mesh
            mesh = if (pending.data.isEmpty) null.also { pending.drop() } else pending.bake().apply { load() }
        }

        fun unload() {
            unload?.unload()
            unload = null
            mesh?.unload()
            mesh = null
            pending?.drop()
            pending = null
            building?.drop()
            building = null
            key = null
            faces = null
        }
    }

    /** A mesh a worker builds while frames are drawn without it */
    class Building {
        private var builder: MeshBuilder? = null
        private var dropped = false

        @Synchronized
        fun finish(builder: MeshBuilder) = if (dropped) builder.drop() else this.builder = builder

        @Synchronized
        fun take(): MeshBuilder? = builder.also { builder = null }

        @Synchronized
        fun drop() {
            dropped = true
            take()?.drop()
        }
    }

    data class Key(val cellX: Int, val cellZ: Int, val relation: CloudGrid.Relation, val radius: Int, val fancy: Boolean)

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

    override fun asyncInit(latch: AbstractLatch) {
        loadTexture()
        joining = true
    }

    /** Drops the mesh and any mesh still being built, then reads the cloud texture again; the next frame builds the mesh from it, or none without a texture. Runs on the render thread. */
    fun reload() {
        unload()
        loadTexture()
    }

    private fun loadTexture() {
        val buffer = context.environment.assets.getOrNull(minecraft("environment/clouds").texture())?.readTexture()
        texture = buffer?.let { CloudGrid.CloudTexture(it.size.x, it.size.y) { x, z -> it.getA(x, z) } }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    private fun canSkip() = stack.none { it.mesh != null } || !profile.enabled || color.a <= 0.0f

    override fun prepareDrawAsync() {
        val texture = this.texture ?: return
        val environment = session.world.environment
        val partial = environment.partial
        color = EnvColor.argb(environment[EnvironmentAttributes.CLOUD_COLOR, partial].argb())
        if (!profile.enabled || color.a <= 0.0f) return
        if (profile.movement) {
            time = session.world.time.age
            this.partial = partial
        }
        resize(profile.layers)
        val camera = context.camera.view.view.eyePosition
        val height = environment[EnvironmentAttributes.CLOUD_HEIGHT, partial]
        val radius = CloudGrid.radius(profile.range)
        for (layer in stack) {
            layer.bottom = CloudGrid.bottom(layer.index, height, camera.y, profile.maxDistance)
            layer.origin = CloudGrid.origin(layer.index, camera.x, camera.z, time, this.partial, texture.width, texture.height)
            val key = Key(layer.origin.cellX, layer.origin.cellZ, CloudGrid.relation(layer.bottom, camera.y), radius, !profile.flat)
            layer.building?.let {
                val built = it.take() ?: continue
                layer.building = null
                if (key == layer.key) layer.pending = built else built.drop()
            }
            if (key == layer.key || layer.pending != null) continue
            layer.key = key
            if (!joining) {
                layer.pending = build(texture, key)
                continue
            }
            val building = Building().also { layer.building = it }
            context.runAsync(forcePool = true) { building.finish(build(texture, key)) }
        }
        joining = false
    }

    /** Meshes are unloaded on the render thread, so removed layers wait for [postPrepareDraw]. */
    private fun resize(count: Int) {
        val stack = this.stack
        if (stack.size == count) return
        removed = removed + stack.drop(count)
        this.stack = List(count) { stack.getOrNull(it) ?: Layer(it) }
    }

    /** Room for the next mesh, from the size of the last one: growing in small steps copied it over and over */
    @Volatile
    private var triangles = 4096

    private fun build(texture: CloudGrid.CloudTexture, key: Key): MeshBuilder {
        val builder = object : MeshBuilder(context, CloudMeshStruct, PrimitiveTypes.TRIANGLE, triangles) {}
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
        triangles = maxOf(4096, data.size / FLOATS + data.size / FLOATS / 8)
        return builder
    }

    override fun unload() {
        for (layer in stack + removed) layer.unload()
        removed = emptyList()
    }

    override fun postPrepareDraw() {
        for (layer in removed) layer.unload()
        removed = emptyList()
        for (layer in stack) layer.swap()
    }

    private fun draw() {
        val camera = context.camera.view.view.eyePosition
        val offset = context.camera.offset.offset
        shader.camera = Vec3f((camera.x - offset.x).toFloat(), (camera.y - offset.y).toFloat(), (camera.z - offset.z).toFloat())
        shader.color = Vec4f(color.r, color.g, color.b, color.a)
        shader.fogEnd = context.camera.fog.state.uniformCloudEnd
        // The farthest layer first: they blend and write depth.
        val stack = this.stack
        val layers = if (stack.size > 1) stack.sortedByDescending { abs(it.bottom + CloudGrid.THICKNESS / 2 - camera.y) } else stack
        for (layer in layers) draw(layer, camera.y)
    }

    private fun draw(layer: Layer, cameraY: Double) {
        val mesh = layer.mesh ?: return
        shader.origin = Vec3f(-layer.origin.offsetX, (layer.bottom - cameraY).toFloat(), -layer.origin.offsetZ)
        if (layer.key?.fancy == true) context.system.enable(RenderingCapabilities.FACE_CULLING) else context.system.disable(RenderingCapabilities.FACE_CULLING)
        if (!drawPack(layer, cameraY)) mesh.draw()
    }

    private fun drawPack(layer: Layer, cameraY: Double): Boolean {
        val pack = context.packSky ?: return false
        val key = layer.key ?: return false
        if (key.radius > PackSky.MAX_CLOUD_RADIUS) return false
        val eye = context.camera.view.view.eyePosition
        val origin = context.camera.offset.offset
        return pack.clouds(layer.faces(texture ?: return false, key), key.fancy, color) { camera ->
            Vec3f(
                (eye.x - origin.x).toFloat() - camera.x - layer.origin.offsetX, (layer.bottom - cameraY).toFloat() + (eye.y - origin.y).toFloat() - camera.y,
                (eye.z - origin.z).toFloat() - camera.z - layer.origin.offsetZ,
            )
        }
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
        private val FLOATS = PrimitiveTypes.TRIANGLE.vertices * CloudMeshStruct.floats

        override fun build(context: RenderContext) = CloudRenderer(context.requireSession(), context)
    }
}
