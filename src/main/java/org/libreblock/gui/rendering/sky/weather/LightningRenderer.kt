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

package org.libreblock.gui.rendering.sky.weather

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.protocol.network.session.play.PlaySession

/** Lightning bolt geometry with additive blending, faded by fog (rendering/sky, rule 56). */
class LightningRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer {
    override val layers = LayerSettings()
    private val shader = context.system.shader.create(libreblock("sky/lightning")) { LightningShader(it) }
    private var mesh: Mesh? = null
    private var pending: MeshBuilder? = null

    override fun registerLayers() {
        layers.register(LightningLayer, shader, this::draw) { mesh == null }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    override fun prepareDrawAsync() {
        val camera = context.camera.view.view.eyePosition
        val scale = (session.world.view.viewDistance / 8.0f).coerceIn(1.0f, 2.5f)
        val bolts = session.world.entities.getInRadius(camera, 64.0 * scale) { it is LightningBolt }
        if (bolts.isEmpty()) {
            pending = null
            return
        }
        val offset = context.camera.offset.offset
        val builder = object : MeshBuilder(context, PositionOnlyMeshStruct, PrimitiveTypes.TRIANGLE, bolts.size * 448) {}
        for (bolt in bolts) {
            bolt as LightningBolt
            val position = bolt.physics.position
            val x = (position.x - offset.x).toFloat()
            val y = (position.y - offset.y).toFloat()
            val z = (position.z - offset.z).toFloat()
            for (segment in LightningGeometry.segments(bolt.flashes.seed)) {
                val quads = LightningGeometry.quads(segment)
                for (quad in 0 until 4) for (index in intArrayOf(0, 1, 2, 2, 3, 0)) {
                    val vertex = quads[quad * 4 + index]
                    builder.data.add(vertex.x + x, vertex.y + y, vertex.z + z)
                }
            }
        }
        pending = builder
    }

    override fun postPrepareDraw() {
        val pending = this.pending
        this.pending = null
        mesh?.unload()
        mesh = pending?.bake()?.apply { load() }
    }

    private fun draw() {
        val mesh = this.mesh ?: return
        shader.color = Vec4f(LightningGeometry.RED, LightningGeometry.GREEN, LightningGeometry.BLUE, LightningGeometry.ALPHA)
        mesh.draw()
    }

    private class LightningShader(native: NativeShader) : Shader(native), ViewProjectionShader, FogShader {
        override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
        override var cameraPosition: Vec3f by cameraPosition()
        override var fog: FogManager by fog()
        var color by uniform("uColor", Vec4f(1.0f))
    }

    private object LightningLayer : RenderLayer {
        override val settings = RenderSettings(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.SOURCE_ALPHA, destinationAlpha = BlendingFunctions.ONE)
        override val priority get() = 1998
    }

    companion object : RendererBuilder<LightningRenderer> {
        override fun build(context: RenderContext) = LightningRenderer(context.requireSession(), context)
    }
}
