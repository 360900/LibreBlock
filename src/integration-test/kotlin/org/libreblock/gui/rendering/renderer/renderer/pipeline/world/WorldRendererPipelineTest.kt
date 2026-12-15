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

package org.libreblock.gui.rendering.renderer.renderer.pipeline.world

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.border.ChunkBorderRenderer
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderRenderer
import org.libreblock.gui.rendering.chunk.markers.GameTestHighlightRenderer
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineRenderer
import org.libreblock.gui.rendering.chunk.transients.TransientBlockRenderer
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.renderer.renderer.pipeline.RendererPipeline
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.ShaderManager
import org.libreblock.gui.rendering.sky.clouds.CloudRenderer
import org.libreblock.gui.rendering.sky.weather.WeatherRenderer
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class WorldRendererPipelineTest {
    private val elements = WorldRendererPipeline::class.java.getFieldOrNull("elements")!!
    val WorldRendererPipeline.elements: Array<PipelineElement> get() = this@WorldRendererPipelineTest.elements.get(this).unsafeCast()

    private val pipeline = RendererManager::class.java.getFieldOrNull("pipeline")!!
    val RendererManager.pipeline: RendererPipeline get() = this@WorldRendererPipelineTest.pipeline.get(this).unsafeCast()


    fun construct() {
        manager()
        renderer()
    }

    fun `register single layer`() {
        val manager = manager()
        val renderer = manager.register(renderer())

        renderer.layers.register(OpaqueLayer, null, renderer::run)

        manager.pipeline.world.rebuild()

        val elements = manager.pipeline.world.elements
        assertEquals(elements.size, 1)
        assertEquals(elements[0].layer, OpaqueLayer)
    }

    fun `register 2 but same layer, check insertion order`() {
        val manager = manager()
        val renderer = manager.register(renderer())

        renderer.layers.register(OpaqueLayer, null, renderer::run)
        renderer.layers.register(layer("abc", OpaqueLayer.priority), null, renderer::run)

        manager.pipeline.world.rebuild()

        val elements = manager.pipeline.world.elements
        assertEquals(elements.size, 2)
        assertEquals(elements[0].layer, OpaqueLayer)
        assertEquals(elements[1].layer.priority, OpaqueLayer.priority)
    }

    fun `register 2 but different layers priority, inserted correct order`() {
        val manager = manager()
        val renderer = manager.register(renderer())

        renderer.layers.register(OpaqueLayer, null, renderer::run)
        renderer.layers.register(layer("abc", 10), null, renderer::run)

        manager.pipeline.world.rebuild()

        val elements = manager.pipeline.world.elements
        assertEquals(elements.size, 2)
        assertEquals(elements[0].layer, OpaqueLayer)
        assertEquals(elements[1].layer.priority, 10)
    }

    fun `register 2 but different layers priority, wrong insertion order`() {
        val manager = manager()
        val renderer = manager.register(renderer())

        renderer.layers.register(layer("abc", 10), null, renderer::run)
        renderer.layers.register(OpaqueLayer, null, renderer::run)

        manager.pipeline.world.rebuild()

        val elements = manager.pipeline.world.elements
        assertEquals(elements.size, 2)
        assertEquals(elements[0].layer, OpaqueLayer)
        assertEquals(elements[1].layer.priority, 10)
    }

    fun `register 4 but different layers`() {
        val manager = manager()
        val renderer = manager.register(renderer())

        renderer.layers.register(layer("a", 10), null, renderer::run)
        renderer.layers.register(OpaqueLayer, null, renderer::run)
        renderer.layers.register(layer("b", -10), null, renderer::run)
        renderer.layers.register(layer("c", -10), null, renderer::run)

        manager.pipeline.world.rebuild()

        val elements = manager.pipeline.world.elements
        assertEquals(elements.size, 4)
        assertEquals(elements[0].layer.unsafeCast<Identified>().identifier.path, "b")
        assertEquals(elements[1].layer.unsafeCast<Identified>().identifier.path, "c")
        assertEquals(elements[2].layer, OpaqueLayer)
        assertEquals(elements[3].layer.unsafeCast<Identified>().identifier.path, "a")
    }

    fun `opaque transparent translucent`() {
        val manager = manager()
        val renderer = manager.register(renderer())

        renderer.layers.register(TransparentLayer, null, renderer::run)
        renderer.layers.register(TranslucentLayer, null, renderer::run)
        renderer.layers.register(OpaqueLayer, null, renderer::run)

        manager.pipeline.world.rebuild()

        val elements = manager.pipeline.world.elements
        assertEquals(elements.size, 3)
        assertEquals(elements[0].layer, OpaqueLayer)
        assertEquals(elements[1].layer, TransparentLayer)
        assertEquals(elements[2].layer, TranslucentLayer)
    }

    fun `different renderer`() {
        val manager = manager()

        val first = manager.register(renderer())
        val second = manager.register(renderer())

        first.layers.register(OpaqueLayer, null, first::run)
        second.layers.register(OpaqueLayer, null, second::run)
        second.layers.register(TranslucentLayer, null, second::run)

        manager.pipeline.world.rebuild()

        val elements = manager.pipeline.world.elements
        assertEquals(elements.size, 3)
        assertEquals(elements[0].layer, OpaqueLayer)
        assertEquals(elements[1].layer, OpaqueLayer)
        assertEquals(elements[2].layer, TranslucentLayer)
    }

    fun `correct render draw order`() {
        val manager = manager()

        val list: MutableList<String> = mutableListOf()

        val first = manager.register(renderer())
        val second = manager.register(renderer())

        first.layers.register(OpaqueLayer, null, { list += "a" })
        second.layers.register(OpaqueLayer, null, { list += "b" })
        second.layers.register(TranslucentLayer, null, { list += "c" })

        manager.pipeline.world.rebuild()

        manager.pipeline.world.draw()

        assertEquals(list, listOf("a", "b", "c"))
    }

    /** rendering/terrain rule 85: without improved transparency the pass-only layers (the cloud target) are skipped and the classic-only ones (clouds) drawn in order */
    fun `classic transparency skips the improved transparency pass`() {
        val manager = manager()
        val list: MutableList<String> = mutableListOf()
        val renderer = manager.register(renderer())
        fun layer(priority: Int, transparency: LayerTransparency) = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority = priority
            override val transparency = transparency
        }
        renderer.layers.register(layer(2500, LayerTransparency.IMPROVED), null, { list += "target" }, prepare = { list += "prepare" })
        renderer.layers.register(layer(2500, LayerTransparency.CLASSIC), null, { list += "clouds" })
        renderer.layers.register(TranslucentLayer, null, { list += "terrain" })
        renderer.layers.register(OpaqueLayer, null, { list += "opaque" })
        manager.pipeline.world.rebuild()

        assertFalse(manager.context.transparency.active)
        manager.pipeline.world.draw()

        assertEquals(list, listOf("opaque", "terrain", "clouds"))
    }

    /** rendering/shaders-core 8.3–8, rendering/terrain 84–87, 94 and 100–101. */
    fun `a skipped outline never starts OIT before a later solid and each stage blits clouds last`() {
        val context = context()
        val session = createSession()
        session::profiles.forceSet(createProfiles())
        context.session = session
        context.camera = Camera(context)
        context::shaders.forceSet(ShaderManager(context))
        context::thread.forceSet(Thread.currentThread())
        val draws = mutableListOf<String>()
        val dummy = context.system as DummyRenderSystem
        context::system.forceSet(object : RenderSystem by dummy {
            override fun createTransparencyTargets() = RecordingTargets(draws)
        })
        val manager = RendererManager(context)
        val layers = manager.register(renderer()).layers
        fun record(layer: RenderLayer, label: String) = layers.register(layer, null, { draws += label })
        fun single(renderer: WorldRenderer): RenderLayer {
            renderer.registerLayers()
            return renderer.layers.elements.single().layer
        }

        // No block targeted: both translucent outline slots exist but skip their draw.
        manager.register(BlockOutlineRenderer(session, context)).registerLayers()
        record(OpaqueLayer, "solid")
        record(single(TransientBlockRenderer(context)), "transient")
        record(EntityLayer.Shadow, "shadow")
        record(EntityLayer.Translucent, "model")
        record(TranslucentLayer, "terrain")
        record(ParticleRenderer.PARTICLE_TRANSLUCENT, "particles")
        record(single(WeatherRenderer(session, context)), "rain")
        record(WorldBorderRenderer.WorldBorderLayer, "border")
        record(EntityLayer.SeeThrough, "see-through")
        val borders = ChunkBorderRenderer(session, context).apply { registerLayers() }
        val markers = GameTestHighlightRenderer(context).apply { registerLayers() }
        record(borders.layers.elements.last().layer, "top lines")
        record(markers.layers.elements.last().layer, "top text")

        val clouds = manager.register(CloudRenderer(session, context))
        val mesh = Mesh(DummyVertexBuffer(dummy, PositionOnlyMeshStruct)).apply { load() }
        CloudRenderer::class.java.getFieldOrNull("mesh")!!.set(clouds, mesh)
        CloudRenderer::class.java.getFieldOrNull("color")!!.set(clouds, EnvColor.WHITE)
        dummy.onDraw = { draws += "cloud mesh" }
        clouds.registerLayers()
        val pipeline = manager.pipeline.world
        pipeline.rebuild()

        fun frame(improved: Boolean, visible: Boolean = true): List<String> {
            session.profiles.gui.hud.oit = improved
            session.profiles.rendering.sky.clouds.enabled = visible
            draws.clear()
            pipeline.draw()
            return draws.toList()
        }
        // rendering/shaders-core 8.5, 8.8–8.9, rendering/block-breaking-outline 26, ui/debug-overlay 8.2: ON_TOP layers draw after translucency and the see-through pass.
        val classic = listOf("solid", "shadow", "transient", "model", "terrain", "particles", "cloud mesh", "rain", "border", "see-through", "top lines", "top text")
        val stage = listOf("terrain", "shadow", "model", "particles", "border", "rain", "cloud blit")
        val improved = listOf("clear clouds", "cloud mesh", "solid", "transient", "bounds") + stage +
            listOf("cull", "transmittance") + stage + "accumulate" + stage + listOf("composite", "see-through", "top lines", "top text")
        assertEquals(frame(false), classic)
        assertEquals(frame(true), improved)
        assertEquals(frame(true, false), improved.filterNot { it == "cloud mesh" || it == "cloud blit" })
        assertEquals(frame(false), classic)
        clouds.unload()
    }

    private class RecordingTargets(private val draws: MutableList<String>) : TransparencyTargets {
        override var stage = 0
        override fun clouds(framebuffer: Framebuffer) { draws += "clear clouds" }
        override fun drawClouds() { draws += "cloud blit" }
        override fun bounds(framebuffer: Framebuffer, depth: FloatArray) { stage = 1; draws += "bounds" }
        override fun cull() { stage = 0; draws += "cull" }
        override fun transmittance() { stage = 2; draws += "transmittance" }
        override fun accumulate() { stage = 3; draws += "accumulate" }
        override fun composite(framebuffer: Framebuffer) { stage = 0; draws += "composite" }
        override fun unload() = Unit
    }

    private fun context(): RenderContext {
        val context = RenderContext::class.java.allocate()
        context.font = FontManager(DummyFontType)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        framebuffers(context)
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        return context
    }

    private fun framebuffers(context: RenderContext) {
        val framebuffer = FramebufferManager::class.java.allocate()
        framebuffer::world.forceSet(WorldFramebuffer::class.java.allocate().apply {
            this::polygonMode.forceSet(PolygonModes.FILL)
            this::size.forceSet(Vec2i(1, 1)._0)
            this::scale.forceSet(1.0f)
            this::framebuffer.forceSet(DummyFramebuffer())

            this::context.forceSet(context)
        })
        context::framebuffer.forceSet(framebuffer)
        context::transparency.forceSet(ImprovedTransparency(context))
    }


    private fun manager(): RendererManager {
        val context = context()
        return RendererManager(context)
    }

    private fun renderer() = object : WorldRenderer {
        override val context get() = Broken()
        override val framebuffer get() = null

        override val layers = LayerSettings()
        override fun registerLayers() = Unit


        fun run(): Unit = TODO()
    }

    private fun layer(name: String, priority: Int) = object : RenderLayer, Identified {
        override val identifier = libreblock(name)
        override val settings = RenderSettings.DEFAULT
        override val priority = priority
    }

    private object TransparentLayer : RenderLayer {
        override val settings = OpaqueLayer.settings
        override val priority get() = 1000
    }
}
