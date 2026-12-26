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

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.particle.mesh.ParticleMeshBuilder
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The billboard mesh built in parallel parts holds the same vertices in the same order as one built in list order (rendering/particles rules 140 to 142). */
@Test(groups = ["particle"])
class ParticleSliceTest {

    private fun create(): ParticleRenderer {
        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::particles.forceSet(ParticleDefinitions())
        context::session.forceSet(createSession(1))
        context::state.forceSet(DataObserver(RenderingStates.RUNNING))
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::light.forceSet(RenderLight(context))
        context::camera.forceSet(Camera(context))
        context::thread.forceSet(Thread.currentThread())
        context.requireSession().state = PlaySessionStates.PLAYING
        return ParticleRenderer(context.requireSession(), context)
    }

    private class Quad(session: PlaySession, private val index: Int, translucent: Boolean) : BillboardParticle(session, index * 0.37, 64.0 + index % 7, -index * 0.11, Vec3d.EMPTY, ParticleTestUtil.Scripted()) {
        override val layer = if (translucent) ParticleLayers.TRANSLUCENT else ParticleLayers.OPAQUE

        init {
            texture = TEXTURE
            quadSize = 0.05f + (index % 5) * 0.03f
            red = (index % 11) / 10.0f
            alpha = (index % 13) / 12.0f
            if (index % 4 == 0) roll = index * 0.01f
            previousRoll = roll
            u0 = 0.25f; u1 = 0.5f; v0 = (index % 8) / 8.0f; v1 = v0 + 0.125f
            previousX = x; previousY = y; previousZ = z
        }

        override fun tick() = Unit
        override fun light(partial: Float) = ParticleLight.pack(index % 16, (index / 16) % 16)
    }

    private data class Built(val vertices: FloatArray, val indices: IntArray)

    private fun ParticleRenderer.sequential(): Pair<Built, Built> {
        val opaque = FloatListUtil.direct(1024, false)
        val translucent = FloatListUtil.direct(1024, false)
        val opaqueIndices = IntListUtil.direct(1024, false)
        val translucentIndices = IntListUtil.direct(1024, false)
        val view = context.camera.view.view
        val (right, up, yawRight) = ParticleRenderer.vectors(view.front, view.rotation.yaw)
        val offset = context.camera.offset.offset.let { Vec3d(it.x.toDouble(), it.y.toDouble(), it.z.toDouble()) }
        val consumer = ParticleConsumer(mapOf(
            ParticleMeshLayer.PARTICLES_OPAQUE to ParticleMeshBuilder(context, opaque, opaqueIndices),
            ParticleMeshLayer.PARTICLES_TRANSLUCENT to ParticleMeshBuilder(context, translucent, translucentIndices),
        ), offset, right, up, yawRight, ParticleRenderer.UP) { _, _ -> null }
        for (particle in engine[ParticleGroups.BILLBOARD]) (particle as BillboardParticle).render(consumer, 0.0f)
        return Built(opaque.toArray().copyOf(opaque.size), opaqueIndices.toArray().copyOf(opaqueIndices.size)) to
            Built(translucent.toArray().copyOf(translucent.size), translucentIndices.toArray().copyOf(translucentIndices.size))
    }

    private fun check(count: Int) {
        val renderer = create()
        val session = renderer.context.requireSession()
        for (index in 0 until count) renderer.engine.add(Quad(session, index, index % 3 == 0))
        renderer.engine.tick()
        assertEquals(renderer.size, count)

        renderer.prepareDrawAsync()
        renderer.postPrepareDraw()
        val (opaque, translucent) = renderer.sequential()
        assertTrue(opaque.vertices.isNotEmpty() && translucent.vertices.isNotEmpty())
        renderer.registerLayers()
        val system = renderer.context.system as DummyRenderSystem
        val draws = ArrayList<DummyVertexBuffer>()
        system.onDraw = { draws += it as DummyVertexBuffer }
        fun checkLayer(layer: RenderLayer, expected: Built) {
            draws.clear()
            renderer.layers.elements.single { it.layer === layer && !it.skipped() }.renderer()
            val draw = draws.single()
            assertEquals(draw.data, expected.vertices)
            assertEquals(draw.indices.toList(), expected.indices.toList())
        }
        try {
            checkLayer(OpaqueLayer, opaque)
            checkLayer(ParticleRenderer.PARTICLE_TRANSLUCENT, translucent)
        } finally {
            renderer.unload()
        }
    }

    fun `billboards are emitted as four corner quads`() {
        val context = create().context
        val data = FloatListUtil.direct(64, false)
        val builder = ParticleMeshBuilder(context, data)
        val texture = DummyTexture()
        val particle = object : BillboardParticle(context.requireSession(), 1.0, 2.0, 3.0, Vec3d.EMPTY, ParticleTestUtil.Scripted()) {
            init {
                this.texture = texture
                quadSize = 0.5f
                u0 = 0.25f; u1 = 0.5f; v0 = 0.0f; v1 = 0.125f
                previousX = x; previousY = y; previousZ = z
            }
        }
        val consumer = ParticleConsumer(mapOf(ParticleMeshLayer.PARTICLES_OPAQUE to builder), Vec3d.EMPTY, Vec3f(1f, 0f, 0f), Vec3f(0f, 1f, 0f), Vec3f(1f, 0f, 0f), Vec3f(0f, 1f, 0f)) { _, _ -> null }
        particle.render(consumer, 0.0f)

        assertEquals(builder.primitive, if (PrimitiveTypes.QUAD in context.system.primitives) PrimitiveTypes.QUAD else PrimitiveTypes.TRIANGLE)
        val stride = ParticleMeshBuilder.ParticleMeshStruct.floats
        assertEquals(data.size, 4 * stride)
        val floats = data.toArray().copyOf(data.size)
        val positions = listOf(
            Triple(1.5f, 1.5f, 3f),
            Triple(1.5f, 2.5f, 3f),
            Triple(0.5f, 2.5f, 3f),
            Triple(0.5f, 1.5f, 3f),
        )
        val uvs = listOf(PackedUV(0.5f, 0.125f), PackedUV(0.5f, 0f), PackedUV(0.25f, 0f), PackedUV(0.25f, 0.125f))
        for (index in 0 until 4) {
            val offset = index * stride
            assertEquals(floats[offset], positions[index].first, 1.0E-6f)
            assertEquals(floats[offset + 1], positions[index].second, 1.0E-6f)
            assertEquals(floats[offset + 2], positions[index].third, 1.0E-6f)
            assertEquals(floats[offset + 3], uvs[index].raw)
        }
        assertEquals(builder._index?.toArray()?.toList(), if (builder.primitive == PrimitiveTypes.QUAD) listOf(0, 1, 2, 3) else listOf(0, 1, 2, 2, 3, 0))
    }

    fun `one slice`() = check(1500)

    fun `parallel slices`() = check(12000)

    fun `uneven slices`() = check(10007)

    private fun route(layer: ParticleLayers, atlas: TextureAtlasType, transparency: TextureTransparencies): ParticleMeshLayer {
        val context = create().context
        val data = ParticleMeshLayer.entries.associateWith { FloatListUtil.direct(64, false) }
        val builders = data.mapValues { ParticleMeshBuilder(context, it.value) }
        val consumer = ParticleConsumer(builders, Vec3d.EMPTY, Vec3f(1f, 0f, 0f), Vec3f(0f, 1f, 0f), Vec3f(1f, 0f, 0f), Vec3f(0f, 1f, 0f)) { _, _ -> null }
        val texture = DummyTexture().apply { this.atlas = atlas; this.transparency = transparency }
        val particle = object : BillboardParticle(context.requireSession(), 0.0, 0.0, 0.0, Vec3d.EMPTY, ParticleTestUtil.Scripted()) {
            override val layer = layer
        }
        consumer.quad(particle, 0.0f, 0.0, 0.0, 0.0, 1f, 0f, 0f, 0f, 1f, 0f, 0, texture)
        return ParticleMeshLayer.entries.single { data.getValue(it).size > 0 }
    }

    fun `by sprite quads choose the resolved atlas and transparency layer`() {
        for ((transparency, layer) in listOf(TextureTransparencies.OPAQUE to ParticleMeshLayer.TERRAIN_OPAQUE, TextureTransparencies.TRANSLUCENT to ParticleMeshLayer.TERRAIN_TRANSLUCENT)) {
            assertEquals(route(ParticleLayers.BY_SPRITE, TextureAtlasType.BLOCKS, transparency), layer)
            assertEquals(route(ParticleLayers.BY_SPRITE, TextureAtlasType.ITEMS, transparency), if (transparency == TextureTransparencies.OPAQUE) ParticleMeshLayer.ITEMS_OPAQUE else ParticleMeshLayer.ITEMS_TRANSLUCENT)
            assertEquals(route(ParticleLayers.BY_SPRITE, TextureAtlasType.PARTICLES, transparency), if (transparency == TextureTransparencies.OPAQUE) ParticleMeshLayer.PARTICLES_OPAQUE else ParticleMeshLayer.PARTICLES_TRANSLUCENT)
        }
        assertEquals(route(ParticleLayers.OPAQUE, TextureAtlasType.ITEMS, TextureTransparencies.TRANSLUCENT), ParticleMeshLayer.PARTICLES_OPAQUE)
        assertEquals(route(ParticleLayers.TRANSLUCENT, TextureAtlasType.BLOCKS, TextureTransparencies.OPAQUE), ParticleMeshLayer.PARTICLES_TRANSLUCENT)
    }

    private companion object {
        val TEXTURE = DummyTexture()
    }
}
