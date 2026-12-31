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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.EntityTestUtil
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.markers.GameTestHighlights
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.border.ChunkBorderRenderer
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderRenderer
import org.libreblock.gui.rendering.chunk.breaking.BlockBreakRenderer
import org.libreblock.gui.rendering.chunk.breaking.BreakAnimation
import org.libreblock.gui.rendering.chunk.entities.BlockEntityGizmoRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.structure.StructureBoxRenderer
import org.libreblock.gui.rendering.chunk.markers.GameTestHighlightRenderer
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineRenderer
import org.libreblock.gui.rendering.chunk.transients.TransientBlockRenderer
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.debug.GizmoMesh
import org.libreblock.gui.rendering.debug.ServerChunksRenderer
import org.libreblock.gui.rendering.debug.WorldDebugRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextShader
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.font.types.truetype.TrueTypeFontType
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.gui.GUIFramebuffer
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.post.PostEffectManager
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.renderer.renderer.pipeline.RendererPipeline
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.ShaderManager
import org.libreblock.gui.rendering.shader.generic.ColorShader
import org.libreblock.gui.rendering.shader.generic.LineShader
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.sky.clouds.CloudRenderer
import org.libreblock.gui.rendering.sky.weather.WeatherRenderer
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.buffer.frame.WaterMaskTarget
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyFontTextureArray
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.time.Duration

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

    fun `always on top pass clears depth before drawing its layers`() {
        val context = context()
        val dummy = context.system as DummyRenderSystem
        val events = mutableListOf<String>()
        dummy.onClear = { buffers -> if (org.libreblock.gui.rendering.system.base.IntegratedBufferTypes.DEPTH_BUFFER in buffers) events += "clear" }
        val manager = RendererManager(context)
        val renderer = manager.register(renderer())
        renderer.layers.register(OpaqueLayer, null, { events += "opaque" })
        val top = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority get() = 10000
            override val oitPhase get() = RenderLayer.OitPhase.ON_TOP
        }
        renderer.layers.register(top, null, { events += "top" })
        val pipeline = manager.pipeline.world
        pipeline.rebuild()
        pipeline.draw()
        assertEquals(events, listOf("opaque", "clear", "top"))
    }

    fun `water mask geometry draws before the main pass and binds its texture unit`() {
        val context = context()
        val events = mutableListOf<String>()
        val target = object : WaterMaskTarget {
            override val unit = 9
            override fun begin(framebuffer: Framebuffer) { events += "begin" }
            override fun finish(framebuffer: Framebuffer) { events += "finish" }
            override fun unload() = Unit
        }
        context::system.forceSet(object : RenderSystem by context.system { override fun createWaterMaskTarget() = target })
        val manager = RendererManager(context)
        val renderer = manager.register(renderer())
        renderer.layers.register(OpaqueLayer, null, { events += "opaque" })
        val pipeline = manager.pipeline.world
        pipeline.rebuild()
        context.transparency.waterMask.submit { events += "mask" }
        pipeline.draw()
        assertEquals(events, listOf("begin", "mask", "finish", "opaque"))
        val shader = DummyNativeShader(context)
        context.transparency.waterMask.apply(shader)
        assertEquals(shader.uints["uWaterMask"], 9)
        assertEquals(shader.samplers["uTextures[9]"], 9)
        events.clear(); pipeline.draw(); context.transparency.waterMask.apply(shader)
        assertEquals(events, listOf("opaque"))
        assertEquals(shader.uints["uWaterMask"], -1)
        context.transparency.unload()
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
        val outlines = manager.register(BlockOutlineRenderer(session, context)).apply { registerLayers() }
        fun translucent(priority: Int) = object : RenderLayer {
            override val settings = RenderSettings(faceCulling = false)
            override val priority get() = priority
            override val transparency get() = LayerTransparency.TRANSLUCENT
        }
        record(OpaqueLayer, "solid")
        for (element in TransientBlockRenderer(context).apply { registerLayers() }.layers.elements) record(element.layer, if (element.layer.transparency == LayerTransparency.TRANSLUCENT) "transient" else "solid transient")
        record(translucentDestroyLayer(context), "overlay")
        record(EntityLayer.Shadow, "shadow")
        record(EntityLayer.Translucent, "model")
        record(translucent(shapeOutlineLayer(outlines).priority), "outline")
        record(translucent(GizmoMesh.PRIORITY), "gizmos")
        record(EntityLayer.TranslucentBlocks, "blocks")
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
        clouds.stack.single().mesh = mesh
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
        val classic = listOf("solid", "solid transient", "shadow", "model", "outline", "gizmos", "blocks", "overlay", "transient", "terrain", "particles", "cloud mesh", "rain", "border", "see-through", "top lines", "top text")
        val stage = listOf("terrain", "shadow", "model", "outline", "gizmos", "blocks", "overlay", "transient", "particles", "border", "rain", "cloud blit")
        val improved = listOf("clear clouds", "cloud mesh", "finish clouds", "solid", "solid transient", "bounds") + stage +
            listOf("cull", "transmittance") + stage + "accumulate" + stage + listOf("composite", "see-through", "top lines", "top text")
        assertEquals(frame(false), classic)
        // The breaking overlay of translucent blocks draws after translucent blocks and items and before translucent terrain.
        assertTrue(classic.indexOf("blocks") < classic.indexOf("overlay") && classic.indexOf("overlay") < classic.indexOf("terrain"))
        assertEquals(frame(true), improved)
        assertEquals(frame(true, false), improved.filterNot { it == "cloud mesh" || it == "cloud blit" })
        assertEquals(frame(false), classic)
        clouds.unload()
    }

    /** rendering/shaders-core 8.5, 8, 33 and rendering/sky 39a: solid name tags and display glyphs share the late solid text layer and blend over the sky before writing depth. */
    fun `name tag and opaque display glyphs share the solid text layer and get the sky underlay first`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val session = entities.session
        val scene = skyScene(context, session)
        val (manager, dummy, draws) = scene

        val zombie = entities.create(Zombie)
        val name = zombie.name
        name.text = TextComponent("A")
        name.compute()
        name.collect(EntityDrawer(entities))
        name.solid.prepare()
        val text = entities.create(TextDisplayEntity).unsafeCast<TextDisplayRenderer>().text
        text.set(TextComponent("A"), 200, 0, 0, 255)
        text.transform = MMat4f()
        text.update(Duration.ZERO)
        text.prepare()

        // Opaque world text draws after solid geometry and before the sky blit; the name tag and the display keep submission order in the same layer.
        assertEquals(name.solid.layer, text.layer)
        assertEquals(name.solid.compareTo(text), 0)
        val blit = scene.sky.layers.elements.maxByOrNull { it.layer.priority }!!.layer
        assertTrue(name.solid.layer.priority > 1400)
        assertTrue(name.solid.layer.priority < blit.priority)

        val layers = manager.register(renderer()).layers
        layers.register(name.solid.layer, null, {
            draws += "name tag"
            name.solid.draw()
            draws += "display"
            text.draw()
        })
        layers.register(TranslucentLayer, null, { draws += "glass" })
        dummy.onDraw = draw@{ buffer ->
            if (buffer === scene.body.buffer) return@draw
            if (buffer === scene.screen.buffer) {
                assertEquals(dummy.framebuffer, context.framebuffer.world.framebuffer)
                assertTrue(dummy[RenderingCapabilities.DEPTH_TEST])
                assertEquals(dummy.depth, DepthFunctions.GREATER_OR_EQUAL)
                assertFalse(dummy[RenderingCapabilities.POLYGON_OFFSET])
                draws += if (dummy.depthMask) "blit" else "background"
            } else {
                assertTrue(dummy.depthMask)
                assertTrue(dummy[RenderingCapabilities.BLENDING])
                assertEquals(dummy.shader.shader, entities.features.text.shader)
                draws += "glyph"
            }
        }
        val pipeline = manager.pipeline.world
        pipeline.rebuild()
        fun frame(oit: Boolean, fog: Boolean, hidden: Boolean) {
            session.profiles.gui.hud.oit = oit
            session.profiles.rendering.fog.improved = fog
            context.camera.fog.state.skipSky = hidden
            draws.clear()
            pipeline.draw()
            val solid = mutableListOf("name tag")
            if (fog && !hidden) solid += "background"
            solid += listOf("glyph", "display", "glyph")
            if (fog && !hidden) solid += "blit"
            val glass = if (oit) listOf("bounds", "glass", "cull", "transmittance", "glass", "accumulate", "glass", "composite") else listOf("glass")
            assertEquals(draws, solid + glass)
        }
        for (oit in listOf(false, true)) for (fog in listOf(false, true)) for (hidden in listOf(false, true)) frame(oit, fog, hidden)
        name.unload()
        text.unload()
        scene.sky.unload()
    }

    /** rendering/shaders-core 8.5, 33 and rendering/sky 39a: sign glyphs blend over the open sky before their depth write blocks the later sky blit. */
    fun `sign text gets the sky underlay before glyphs write depth`() {
        val context = EntityRendererTestUtil.createContext()
        val session = context.requireSession()
        val scene = skyScene(context, session)
        val (manager, dummy, draws) = scene

        val state = IT.REGISTRIES.block["minecraft:oak_sign"]!!.states.default
        val sign = SignBlockEntity(session, BlockPosition(0, 64, 30), state)
        sign.front.text[0] = TextComponent("A")
        sign.front.filtered[0] = TextComponent("A")
        val system = BlockEntityRenderSystem.of(context).apply { load() }
        val signRenderer = SignTextRenderer(sign, context)
        val blockEntities = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority get() = 500
        }
        val layers = manager.register(renderer()).layers
        layers.register(blockEntities, null, { signRenderer.draw() })
        layers.register(TranslucentLayer, null, { draws += "glass" })
        dummy.onDraw = draw@{ buffer ->
            if (buffer === scene.body.buffer) return@draw
            if (buffer === scene.screen.buffer) {
                assertEquals(dummy.framebuffer, context.framebuffer.world.framebuffer)
                assertTrue(dummy[RenderingCapabilities.DEPTH_TEST])
                assertEquals(dummy.depth, DepthFunctions.GREATER_OR_EQUAL)
                assertFalse(dummy[RenderingCapabilities.POLYGON_OFFSET])
                draws += if (dummy.depthMask) "blit" else "background"
            } else {
                assertTrue(dummy.depthMask)
                assertTrue(dummy[RenderingCapabilities.BLENDING])
                assertEquals(dummy.shader.shader, system.text)
                draws += "glyph"
            }
        }
        val pipeline = manager.pipeline.world
        pipeline.rebuild()
        fun frame(oit: Boolean, fog: Boolean, hidden: Boolean) {
            session.profiles.gui.hud.oit = oit
            session.profiles.rendering.fog.improved = fog
            context.camera.fog.state.skipSky = hidden
            draws.clear()
            pipeline.draw()
            val solid = mutableListOf<String>()
            if (fog && !hidden) solid += "background"
            solid += "glyph"
            if (fog && !hidden) solid += "blit"
            val glass = if (oit) listOf("bounds", "glass", "cull", "transmittance", "glass", "accumulate", "glass", "composite") else listOf("glass")
            assertEquals(draws, solid + glass)
        }
        for (oit in listOf(false, true)) for (fog in listOf(false, true)) for (hidden in listOf(false, true)) frame(oit, fog, hidden)
        signRenderer.unload()
        BlockEntityRenderSystem.unload(context)
        scene.sky.unload()
    }

    /** rendering/shaders-core 8.5, 33 and 42: an opaque block-entity model behind a partially covered opaque display glyph keeps its pixel in reversed depth. */
    fun `opaque display glyph draws after a block entity model and blends over it`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val session = entities.session
        val scene = skyScene(context, session)
        val (manager, dummy, draws) = scene
        val text = entities.create(TextDisplayEntity).unsafeCast<TextDisplayRenderer>().text
        text.set(TextComponent("A"), 200, 0, 0, 255)
        text.transform = MMat4f()
        text.update(Duration.ZERO)
        text.prepare()

        val model = Mesh(DummyVertexBuffer(dummy, PositionOnlyMeshStruct)).apply { load() }
        var depth = 0.0f
        var color = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f)
        var modelDrawn = false
        var glyphDrawn = false
        fun passes(fragment: Float) = fragment >= depth
        val blockEntities = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority get() = 500
        }
        val outline = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority get() = 1400
        }
        val solidCrumbling = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority get() = 1350
        }
        val layers = manager.register(renderer()).layers
        layers.register(blockEntities, null, { model.draw() })
        layers.register(solidCrumbling, null, { draws += "solid crumbling" })
        layers.register(outline, null, { draws += "outline" })
        layers.register(text.layer, null, { text.draw() })
        dummy.onDraw = { buffer ->
            when (buffer) {
                scene.body.buffer -> Unit
                scene.screen.buffer -> {
                    assertTrue(dummy[RenderingCapabilities.DEPTH_TEST])
                    assertEquals(dummy.depth, DepthFunctions.GREATER_OR_EQUAL)
                    assertFalse(dummy[RenderingCapabilities.POLYGON_OFFSET])
                    val name = if (dummy.depthMask) "blit" else "background"
                    val fragment = 0.0f
                    if (passes(fragment)) {
                        color = floatArrayOf(0.5f, 0.7f, 1.0f, 1.0f)
                        if (dummy.depthMask) depth = fragment
                    }
                    draws += name
                }
                model.buffer -> {
                    assertFalse(dummy[RenderingCapabilities.BLENDING])
                    assertTrue(dummy.depthMask)
                    assertEquals(dummy.depth, DepthFunctions.GREATER_OR_EQUAL)
                    val fragment = 0.4f
                    if (passes(fragment)) {
                        modelDrawn = true
                        color = floatArrayOf(0.0f, 0.0f, 1.0f, 1.0f)
                        if (dummy.depthMask) depth = fragment
                    }
                    draws += "model"
                }
                else -> {
                    assertEquals(dummy.shader.shader, entities.features.text.shader)
                    assertTrue(dummy[RenderingCapabilities.BLENDING])
                    assertTrue(dummy.depthMask)
                    assertEquals(dummy.depth, DepthFunctions.GREATER_OR_EQUAL)
                    val fragment = 0.8f
                    if (passes(fragment)) {
                        glyphDrawn = true
                        color = floatArrayOf(0.5f + color[0] * 0.5f, color[1] * 0.5f, color[2] * 0.5f, 0.5f + color[3] * 0.5f)
                        if (dummy.depthMask) depth = fragment
                    }
                    draws += "glyph"
                }
            }
        }
        val pipeline = manager.pipeline.world
        pipeline.rebuild()
        for (fog in listOf(false, true)) {
            session.profiles.gui.hud.oit = false
            session.profiles.rendering.fog.improved = fog
            context.camera.fog.state.skipSky = false
            depth = 0.0f
            color = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f)
            modelDrawn = false
            glyphDrawn = false
            draws.clear()
            pipeline.draw()
            assertTrue(modelDrawn, "the block entity model behind the glyph must not be depth-rejected: $draws")
            assertTrue(glyphDrawn)
            assertEquals(color, floatArrayOf(0.5f, 0.0f, 0.5f, 1.0f))
            assertTrue(draws.indexOf("model") < draws.indexOf("outline"))
            assertTrue(draws.indexOf("solid crumbling") < draws.indexOf("glyph"))
            assertTrue(draws.indexOf("outline") < draws.indexOf("glyph"))
            if (fog) assertTrue(draws.indexOf("glyph") < draws.indexOf("blit"))
        }
        text.unload()
        scene.sky.unload()
    }

    /** rendering/block-breaking-outline 26 and rendering/shaders-core 8, 9: alpha 0.375 error boxes use the translucent gizmo phase in classic and the unified OIT pass. */
    fun `structure error marker boxes draw in the translucent gizmo phase in both modes`() {
        val context = EntityRendererTestUtil.createContext()
        val session = context.requireSession()
        session::profiles.forceSet(createProfiles())
        context.environment = RenderEnvironment.from(session)
        context::thread.forceSet(Thread.currentThread())
        framebuffers(context)
        val dummy = context.system as DummyRenderSystem
        val draws = mutableListOf<String>()
        val targets = RecordingTargets(draws)
        context::system.forceSet(object : RenderSystem by dummy {
            override fun createTransparencyTargets() = targets
        })
        val manager = RendererManager(context)
        context::renderer.forceSet(manager)
        val gizmos = manager.register(BlockEntityGizmoRenderer)!!
        gizmos.registerLayers()
        val entity = TestInstanceBlockBlockEntity(session, BlockPosition(), TestBlockStates.OPAQUE1)
        entity.errors += TestInstanceBlockBlockEntity.Error(intArrayOf(0, 0, 0), null)
        val renderer = StructureBoxRenderer(entity, context)
        val blockEntities = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority get() = 500
        }
        val outline = shapeOutlineLayer(BlockOutlineRenderer(session, context).apply { registerLayers() })
        val layers = manager.register(renderer()).layers
        layers.register(blockEntities, null, { draws += "block entity"; renderer.draw() })
        layers.register(outline, null, { draws += "outline" })
        layers.register(EntityLayer.TranslucentBlocks, null, { draws += "glass" })
        layers.register(TranslucentLayer, null, { draws += "water" })
        val expectedColor = RGBAColor(1.0f, 0.0f, 0.0f, 0.375f).rgba
        dummy.onDraw = { buffer ->
            assertTrue(dummy[RenderingCapabilities.DEPTH_TEST])
            assertEquals(dummy.depth, DepthFunctions.GREATER_OR_EQUAL)
            assertTrue(dummy[RenderingCapabilities.BLENDING])
            assertFalse(dummy.depthMask)
            assertFalse(dummy[RenderingCapabilities.POLYGON_OFFSET])
            assertFalse(dummy[RenderingCapabilities.FACE_CULLING])
            assertEquals(dummy.shader.shader, context.shaders.genericColorShader)
            val data = (buffer as DummyVertexBuffer).data
            assertTrue(data.isNotEmpty())
            val stride = buffer.struct.floats
            for (vertex in 0 until data.size / stride) {
                assertEquals(data[vertex * stride + stride - 1].toRawBits(), expectedColor)
            }
            draws += if (targets.stage == 0) "error box" else "error box ${targets.stage}"
        }
        val pipeline = manager.pipeline.world
        pipeline.rebuild()
        fun frame(oit: Boolean) {
            session.profiles.gui.hud.oit = oit
            gizmos.prePrepareDraw()
            draws.clear()
            pipeline.draw()
        }
        frame(false)
        assertEquals(draws, listOf("block entity", "outline", "error box", "glass", "water"))
        frame(true)
        assertEquals(draws, listOf(
            "block entity",
            "bounds", "water", "outline", "error box 1", "glass",
            "cull", "transmittance", "water", "outline", "error box 2", "glass",
            "accumulate", "water", "outline", "error box 3", "glass",
            "composite",
        ))
        frame(false)
        assertEquals(draws, listOf("block entity", "outline", "error box", "glass", "water"))
        manager.unload()
        BlockEntityRenderSystem.unload(context)
    }

    /** The test instance error text is built for the glyph renderer and drawn as an always-on-top billboard label. */
    fun `structure error marker text is submitted and drawn`() {
        val context = EntityRendererTestUtil.createContext()
        val session = context.requireSession()
        session::profiles.forceSet(createProfiles())
        context.environment = RenderEnvironment.from(session)
        context::thread.forceSet(Thread.currentThread())
        context::queue.forceSet(Queue(runner = Runnable::run))
        loadFont(context)
        (context.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
        framebuffers(context)
        val dummy = context.system as DummyRenderSystem
        val draws = mutableListOf<String>()
        val targets = RecordingTargets(draws)
        context::system.forceSet(object : RenderSystem by dummy {
            override fun createTransparencyTargets() = targets
        })
        val manager = RendererManager(context)
        context::renderer.forceSet(manager)
        val gizmos = manager.register(BlockEntityGizmoRenderer)!!
        gizmos.registerLayers()
        val position = intArrayOf(10, 64, -3)
        val text = TextComponent("ab")
        val entity = TestInstanceBlockBlockEntity(session, BlockPosition(), TestBlockStates.OPAQUE1)
        entity.errors += TestInstanceBlockBlockEntity.Error(position, text)
        entity.errors += TestInstanceBlockBlockEntity.Error(position, TextComponent("ab".repeat(100)))
        val renderer = StructureBoxRenderer(entity, context)
        val blockEntities = object : RenderLayer {
            override val settings = RenderSettings()
            override val priority get() = 500
        }
        val layers = manager.register(renderer()).layers
        layers.register(blockEntities, null, { draws += "block entity"; renderer.draw() })

        val characters = mutableListOf<Int>()
        var textMatrix: Mat4f? = null
        var textTint = 0
        // the session's shared text shader, left fogged by the water level labels
        context.shaders.billboardTextShader.fogged = 1
        dummy.onDraw = draw@{ buffer ->
            if (buffer.struct != BillboardTextMeshBuilder.BillboardTextMeshStruct) return@draw
            val shader = dummy.shader.shader
            assertTrue(shader is BillboardTextShader)
            val billboard = shader as BillboardTextShader
            assertSame(billboard, context.shaders.billboardTextShader)
            assertEquals(billboard.fogged, 0)
            characters += (buffer as DummyVertexBuffer).data.size / buffer.struct.floats / 4
            textMatrix = textMatrix ?: billboard.matrix
            textTint = billboard.tint.rgb
            assertTrue(dummy[RenderingCapabilities.BLENDING])
            assertEquals(dummy.depth, DepthFunctions.ALWAYS)
            assertFalse(dummy.depthMask)
            assertFalse(dummy[RenderingCapabilities.FACE_CULLING])
        }
        val pipeline = manager.pipeline.world
        pipeline.rebuild()
        gizmos.prePrepareDraw()
        draws.clear()
        pipeline.draw()
        assertEquals(characters, listOf(2, 200))
        assertEquals(textTint, ChatColors.WHITE.rgb)
        val offset = context.camera.offset.offset
        val width = ChatComponentRenderer.render3d(context, BillboardTextFeature.PROPERTIES, BillboardTextFeature.MAX_SIZE, BillboardTextMeshBuilder(context), text, null).size.x
        assertTrue(width > 0.0f)
        val rotation = context.camera.view.view.rotation
        assertEquals(textMatrix, GameTestHighlightRenderer.textMatrix(StructureBoxRenderer.labelPosition(position, offset), rotation, width))
        assertTrue(draws.contains("block entity"))
        manager.unload()
        BlockEntityRenderSystem.unload(context)
    }

    /** Classic: translucent gizmos after the shape outlines, before translucent blocks; improved: in every OIT stage. Neither writes depth nor offsets polygons. */
    private fun assertTranslucentGizmos(scene: GizmoScene, opaquePriority: Int?, colors: Map<Int, Int>, events: List<String>) {
        val opaqueLayer = opaquePriority != null
        val opaque = scene.layers.filter { it.transparency == LayerTransparency.OPAQUE }
        val translucent = scene.layers.filter { it.transparency == LayerTransparency.TRANSLUCENT }
        if (opaqueLayer) {
            val entry = opaque.single()
            assertEquals(entry.priority, opaquePriority)
            assertFalse(entry.settings.polygonOffset)
        } else {
            assertTrue(opaque.isEmpty(), "unexpected opaque layers: ${opaque.map { it.priority }}")
        }
        assertEquals(translucent.size, 1)
        val entry = translucent.single()
        assertEquals(entry.priority, GizmoMesh.PRIORITY)
        assertFalse(entry.settings.polygonOffset)
        assertEquals(scene.layers.size, if (opaqueLayer) 2 else 1, "unexpected gizmo layers: ${scene.layers.map { it.transparency }}")

        scene.frame(false)
        assertEquals(scene.events, events, "${scene.events}")
        for ((color, count) in colors) assertEquals(scene.records.sumOf { r -> r.colors.count { it == color } }, count)
        for (record in scene.records) {
            assertEquals(record.stage, 0)
            assertTrue(record.blending)
            assertFalse(record.faceCulling)
            assertEquals(record.depth, DepthFunctions.GREATER_OR_EQUAL)
            val solid = record.colors.all { RGBAColor(it).alpha == 255 }
            assertEquals(record.depthMask, solid && opaqueLayer)
            assertFalse(record.polygonOffset)
        }
        val classic = scene.records.toList()

        scene.frame(true)
        for (stage in 0..ImprovedTransparency.STAGES) {
            val drawn = scene.records.filter { it.stage == stage }
            for ((color, count) in colors) assertEquals(drawn.sumOf { r -> r.colors.count { it == color } }, if (stage == 0) 0 else count)
            if (stage != 0) for (record in drawn) assertFalse(record.depthMask || record.polygonOffset)
        }
        scene.frame(false)
        assertEquals(scene.records, classic)
    }

    fun `chunk border outer posts use the translucent gizmo phase in classic and improved`() {
        val scene = gizmoScene(DebugEntries.CHUNK_BORDERS) { ChunkBorderRenderer(it.session!!, it) }
        assertTranslucentGizmos(scene, 1500, mapOf(RGBAColor(255, 0, 0, 127).rgba to 16), listOf("opaque", "outline", "translucent", "water", "top"))
        scene.manager.unload()
    }

    fun `debug translucent solid faces and water boxes use the translucent gizmo phase in classic and improved`() {
        val scene = gizmoScene(minecraft("visualize_solid_faces"), minecraft("visualize_water_levels")) {
            (it.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
            it.session!!.world[BlockPosition()] = TestBlockStates.OPAQUE1
            it.session!!.world[BlockPosition(1, 0, 0)] = IT.REGISTRIES.block["minecraft:water"]!!.states.default
            WorldDebugRenderer(it.session!!, it)
        }
        assertTranslucentGizmos(scene, 1480, mapOf(RGBAColor(255, 0, 0, 96).rgba to 6, RGBAColor(0, 255, 0, 38).rgba to 6), listOf("outline", "translucent", "label", "water"))
        val camera = scene.context.camera.matrix
        assertEquals(scene.context.shaders.genericColorShader.viewProjectionMatrix, camera.projectionMatrix * CameraUtil.layering(ColorShader.LAYER_BIAS) * camera.viewMatrix)
        scene.manager.unload()
    }

    fun `sky light draws data edges then active edges and both surfaces behind terrain`() {
        val scene = gizmoScene(minecraft("visualize_sky_light_sections")) {
            val session = it.session!!
            session.player.forceTeleport(Vec3d(3.5, 65.0, -2.5))
            session.world.dimension = session.world.dimension.copy(light = true, skyLight = true)
            session.world.light.setEmpty(0, 4, -1, false)
            WorldDebugRenderer(session, it)
        }
        scene.frame(false)
        val (lines, faces) = scene.records
        assertEquals(lines.colors.map { RGBAColor(it).argb }, List(12) { 0xFFFFFF00.toInt() } + List(12) { 0xFF3F1F00.toInt() })
        assertEquals(faces.colors.map { RGBAColor(it).argb }, List(6) { 0x3FFFFF00 } + List(54) { 0x1F3F1F00 })
        assertEquals(lines.depth, DepthFunctions.GREATER_OR_EQUAL)
        assertEquals(faces.depth, DepthFunctions.GREATER_OR_EQUAL)
        assertFalse(faces.faceCulling)
        assertFalse(faces.depthMask)
        scene.manager.unload()
    }

    /** One screen-space quad of 2.5 pixels per edge, in the solid phase. */
    fun `debug shape outlines are 2,5 pixels wide`() {
        lateinit var renderer: WorldDebugRenderer
        lateinit var shader: LineShader
        val scene = gizmoScene(minecraft("visualize_collision_boxes"), extra = { _, _ ->
            shader = renderer.layers.elements.single { it.layer.oitPhase == RenderLayer.OitPhase.SOLID }.shader as LineShader
        }) {
            it.session!!.world[BlockPosition()] = TestBlockStates.OPAQUE1
            WorldDebugRenderer(it.session!!, it).also { created -> renderer = created }
        }
        for (oit in listOf(false, true)) {
            assertNull(renderer.mesh)
            shader.lineWidth = 1.0f
            scene.frame(oit)
            assertEquals(shader.lineWidth, 2.5f)
            assertTrue(shader.clip)
            val record = scene.records.single()
            assertEquals(record.colors, List(12) { ChatColors.WHITE.rgba })
            assertTrue(record.depthMask)
            assertFalse(record.faceCulling)
        }
        scene.context.debug[minecraft("visualize_collision_boxes")] = DebugEntryStatus.NEVER
        scene.frame(false, prepare = true)
        assertTrue(scene.records.isEmpty())
        scene.manager.unload()
    }

    /** Digits drawn for the first time render a cold glyph ('8') that needs a page upload; the other digits have distinct widths. */
    private fun digitFont(context: RenderContext): FontManager {
        val bytes = javaClass.getResourceAsStream("/font/boxes.ttf")!!.readAllBytes()
        val type = TrueTypeFontType.load(bytes, TrueTypeFontType.parse(mapOf("file" to "test:boxes.ttf")), DynamicGlyphAtlas(context.textures.font), MissingGlyph.create(null))
        val cold = type['A'.code]!!
        val digits = (0..9).associate { ('0' + it).code to if (it == 8) cold else DummyCodePointRenderer(advance = 10.0f + it) }
        return FontManager(object : FontType {
            override fun get(codePoint: Int) = digits[codePoint]
        })
    }

    private inner class WaterScene(entries: Array<ResourceLocation>, extra: (GizmoScene, LayerSettings) -> Unit = { _, _ -> }, world: (PlaySession) -> Unit) {
        lateinit var renderer: WorldDebugRenderer
        val scene = gizmoScene(*entries, extra = extra) {
            it.font = digitFont(it)
            val session = it.session!!
            session.player.physics.forceTeleport(Vec3d(0.5, 0.0, 0.5))
            world(session)
            WorldDebugRenderer(session, it).also { renderer = it }
        }
        val context get() = scene.context
        val water get() = context.session!!.registries.fluid[WaterFluid]!!

        fun width(digit: String) = ChatComponentRenderer.render3d(context, BillboardTextFeature.PROPERTIES, BillboardTextFeature.MAX_SIZE, BillboardTextMeshBuilder(context), ChatComponent.of(digit), null).size.x

        /** The label matrix of [digit] at the fluid top [position] of the world. */
        fun matrix(digit: String, position: Vec3d): Mat4f {
            val offset = context.camera.offset.offset
            return GameTestHighlightRenderer.textMatrix(Vec3f(position - offset), context.camera.view.view.rotation, width(digit))
        }

        fun assertLabels(expected: List<Pair<String, Vec3d>>) {
            assertEquals(scene.labels.map { it.matrix }, expected.map { (digit, position) -> matrix(digit, position) })
            for (label in scene.labels) {
                assertTrue(label.shared)
                assertEquals(label.tint, RGBColor(0, 0, 0))
                assertEquals(label.fogged, 1)
                // glyph cores in opaque white tinted black: black where they overlap each other or a box
                assertEquals(label.tints, listOf(RGBAColor(255, 255, 255, 255).rgba))
                assertTrue(label.blending)
                assertFalse(label.depthMask)
                // depth tested like the boxes
                assertEquals(label.depth, DepthFunctions.GREATER_OR_EQUAL)
                assertEquals(label.stage, 0)
            }
            val events = scene.events.filter { it != "outline" && it != "water" }
            if (scene.labels.isNotEmpty()) assertTrue(events.lastIndexOf("translucent") < events.indexOf("label"), "$events")
        }
    }

    /** Black, fogged, depth tested fluid amounts over the boxes of the water around the player, in classic and improved. */
    fun `water level labels draw the fluid amount over the water boxes`() {
        val water = WaterScene(arrayOf(minecraft("visualize_water_levels"))) { session ->
            val block = IT.REGISTRIES.block["minecraft:water"]!!
            val source = block.states.default
            session.world[BlockPosition(1, 0, 0)] = source
            session.world[BlockPosition(2, 0, 0)] = block.states.withProperties(FluidBlock.LEVEL to 3)
            session.world[BlockPosition(3, 0, 0)] = source
            session.world[BlockPosition(3, 1, 0)] = source
            session.world[BlockPosition(4, 0, 0)] = IT.REGISTRIES.block["minecraft:lava"]!!.states.default
            // a camera away from the player: the water levels stay around the player
            val camera = EntityTestUtil.createEntity(session, Sheep)!!.apply { init() }
            camera.physics.forceTeleport(Vec3d(28.5, 0.0, 28.5))
            session.camera.entity = camera
        }
        val scene = water.scene
        // entity rendering off: the labels do not need the entities renderer
        assertNull(scene.context.renderer[EntitiesRenderer])
        val array = scene.context.textures.font as DummyFontTextureArray
        val top = water.water.getHeight(IT.REGISTRIES.block["minecraft:water"]!!.states.default).toDouble()
        val flowing = water.water.getHeight(scene.context.session!!.world[BlockPosition(2, 0, 0)]).toDouble()
        assertEquals(scene.context.session!!.world[BlockPosition(2, 0, 0)].fluidContent.level, 5)
        val expected = listOf("8" to Vec3d(1.5, top, 0.5), "5" to Vec3d(2.5, flowing, 0.5), "8" to Vec3d(3.5, 1.0, 0.5), "8" to Vec3d(3.5, 1.0 + top, 0.5))
        for (oit in listOf(false, true, false)) {
            scene.frame(oit, prepare = true)
            // the cold glyph's page is written before any label draws
            assertTrue(scene.labels.isNotEmpty() && scene.labels.all { it.written > 0 }, "${scene.labels.map { it.written }} ${array.added}")
            water.assertLabels(expected)
            assertEquals(scene.records.sumOf { r -> r.colors.count { it == RGBAColor(0, 255, 0, 38).rgba } }, 6 * 4 * if (oit) ImprovedTransparency.STAGES else 1)
        }
        scene.manager.unload()
    }

    /** The water level labels and the game test markers share one billboard text shader, loaded on first use per session and there without entities. */
    fun `debug labels and game test markers share one text shader`() {
        val water = WaterScene(arrayOf(minecraft("visualize_water_levels")), extra = { scene, _ ->
            val highlights = scene.manager.register(GameTestHighlightRenderer(scene.context))
            highlights.registerLayers()
            (scene.context.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
            scene.context.session!!.debugSubscriber.highlight(BlockPosition(), BlockPosition(), Long.MAX_VALUE - GameTestHighlights.DURATION)
        }) { session ->
            session.world[BlockPosition(1, 0, 0)] = IT.REGISTRIES.block["minecraft:water"]!!.states.default
        }
        val context = water.context
        assertNull(context.renderer[EntitiesRenderer])
        context.shaders.unloadPlay()
        val markers = GameTestHighlightRenderer(context).apply { registerLayers() }
        val labels = WorldDebugRenderer(context.session!!, context).apply { registerLayers() }
        // the layers bind it when they draw: registering them neither creates nor loads it
        assertEquals(labels.layers.elements.map { it.layer.oitPhase to (it.shader == null) }, listOf(RenderLayer.OitPhase.SOLID to false, RenderLayer.OitPhase.FEATURES to false, RenderLayer.OitPhase.SEE_THROUGH to true))
        assertEquals(markers.layers.elements.map { it.layer.oitPhase to (it.shader == null) }, listOf(RenderLayer.OitPhase.FEATURES to false, RenderLayer.OitPhase.ON_TOP to true))
        val loaded = context.system.shader.toList()
        labels.postInit(SimpleLatch(0))
        val shader = context.shaders.billboardTextShader
        assertTrue(shader in context.system.shader)
        assertEquals(context.system.shader.toSet() - loaded.toSet(), setOf(shader, labels.layers.elements.first().shader))
        // the markers find it loaded and do not load it a second time
        shader.unload()
        markers.postInit(SimpleLatch(0))
        assertSame(context.shaders.billboardTextShader, shader)
        assertFalse(shader in context.system.shader)
        shader.load()

        // the session's end unloads it, and the next session gets its own with the fog of its own camera
        context.shaders.unloadPlay()
        assertFalse(shader in context.system.shader)
        // its join creates it with the shaders to compile ahead, the first use loads that one
        context.shaders.preparePlay()
        val created = context.shaders::class.java.getDeclaredField("billboardText").apply { isAccessible = true }.get(context.shaders)
        assertNotNull(created)
        assertEquals(context.system.shader.toSet(), loaded.toSet() + labels.layers.elements.first().shader)
        val next = context.shaders.billboardTextShader
        assertSame(next, created)
        assertNotSame(next, shader)
        assertTrue(next in context.system.shader)

        // fogged water level labels, then never fogged marker text with the same shader, in every frame
        for (oit in listOf(false, true, false)) {
            water.scene.frame(oit, prepare = true)
            assertTrue(water.scene.labels.isNotEmpty() && water.scene.labels.all { it.shared && it.fogged == 1 }, "${water.scene.labels}")
            assertTrue(water.scene.topTexts.isNotEmpty(), "${water.scene.events}")
            assertEquals(water.scene.topTexts.toSet(), setOf(TopTextDraw(shared = true, fogged = 0)))
        }
        water.scene.manager.unload()
    }

    /** A rebase moves the boxes and labels in the same frame, and turning the water levels off drops both while another visualizer stays. */
    fun `water level boxes and labels change together`() {
        val water = WaterScene(arrayOf(minecraft("visualize_water_levels"), minecraft("visualize_solid_faces"))) { session ->
            session.world[BlockPosition(0, 0, 1)] = TestBlockStates.OPAQUE1
            session.world[BlockPosition(1, 0, 0)] = IT.REGISTRIES.block["minecraft:water"]!!.states.default
        }
        val scene = water.scene
        val top = water.water.getHeight(IT.REGISTRIES.block["minecraft:water"]!!.states.default).toDouble()
        scene.frame(false, prepare = true)
        water.assertLabels(listOf("8" to Vec3d(1.5, top, 0.5)))
        for (oit in listOf(false, true)) {
            val mesh = water.renderer.mesh
            val offset = scene.context.camera.offset.offset
            (scene.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(if (oit) 0.0 else 100000.0, 0.0, 0.0)
            scene.context.camera.offset.draw()
            assertNotEquals(scene.context.camera.offset.offset, offset)
            scene.frame(oit, prepare = true)
            assertNotSame(water.renderer.mesh, mesh)
            water.assertLabels(listOf("8" to Vec3d(1.5, top, 0.5)))
        }

        scene.context.debug[minecraft("visualize_water_levels")] = DebugEntryStatus.NEVER
        for (oit in listOf(false, true)) {
            scene.frame(oit, prepare = true)
            assertEquals(scene.labels, emptyList<LabelDraw>())
            val colors = scene.records.flatMap { it.colors }
            assertFalse(RGBAColor(0, 255, 0, 38).rgba in colors)
            assertTrue(RGBAColor(255, 0, 0, 96).rgba in colors)
        }
        scene.manager.unload()
    }

    /** Every block near the camera carries its light level, coloured by level. */
    fun `light level labels draw coloured digits`() {
        for (entry in listOf("visualize_block_light_levels", "visualize_sky_light_levels")) {
            val water = WaterScene(arrayOf(minecraft(entry))) {}
            val scene = water.scene
            val session = scene.context.session!!
            val levels = WorldDebugRenderer.lightLevels(session.world, session.camera.entity.physics.positionInfo.position).map { if ("sky" in entry) it.second.sky else it.second.block }
            for (oit in listOf(false, true)) {
                scene.frame(oit, prepare = true)
                assertTrue(scene.labels.isNotEmpty())
                assertEquals(scene.labels.map { it.tint }, levels.map { WorldDebugRenderer.lightColor(it) })
                assertTrue(scene.labels.all { it.shared && it.depth == DepthFunctions.GREATER_OR_EQUAL })
            }
            scene.context.debug[minecraft(entry)] = DebugEntryStatus.NEVER
            scene.frame(false, prepare = true)
            assertEquals(scene.labels, emptyList<LabelDraw>())
            scene.manager.unload()
        }
    }

    /** 25 x 25 white always-on-top chunk labels at 0.85 times the camera height, only on a hosted world. */
    fun `chunk labels draw on a hosted world only`() {
        lateinit var renderer: ServerChunksRenderer
        val scene = gizmoScene(minecraft("visualize_chunks_on_server"), extra = { scene, _ ->
            renderer = scene.manager.register(ServerChunksRenderer(scene.context))
            renderer.registerLayers()
            (scene.context.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
        }) { ChunkBorderRenderer(it.session!!, it) }
        val context = scene.context
        val session = context.session!!
        renderer.prePrepareDraw()
        scene.frame(false)
        assertEquals(scene.topTexts, emptyList<TopTextDraw>())

        SingleplayerSessions.attach(session, SingleplayerManager::class.java.allocate())
        (context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.0, 100.0, 0.0)
        renderer.prePrepareDraw()
        scene.frame(false)
        assertEquals(scene.topTexts, List(625) { TopTextDraw(shared = true, fogged = 0) })
        val shader = context.shaders.billboardTextShader
        assertEquals(shader.tint, ChatColors.WHITE.rgb())
        val width = ChatComponentRenderer.render3d(context, BillboardTextFeature.PROPERTIES, BillboardTextFeature.MAX_SIZE, BillboardTextMeshBuilder(context), ChatComponent.of("Client: 0n/a"), null).size.x
        val chunk = session.camera.entity.physics.positionInfo.position.chunkPosition
        val last = Vec3d((chunk.x + 12) * 16 + 8.0, 85.0, (chunk.z + 12) * 16 + 8.0)
        assertEquals(shader.matrix, GameTestHighlightRenderer.textMatrix(Vec3f(last - context.camera.offset.offset), context.camera.view.view.rotation, width, 2.4f))
        SingleplayerSessions.detach(session)
        scene.manager.unload()
    }

    /** rendering/block-breaking-outline 26, ui/debug-overlay 8.2: always-on-top lines and text draw after glass, water and see-through text in both modes. */
    fun `always on top gizmos draw after translucency and see-through text`() {
        val scene = gizmoScene(DebugEntries.CHUNK_BORDERS, extra = { scene, layers ->
            val highlights = scene.manager.register(GameTestHighlightRenderer(scene.context))
            highlights.registerLayers()
            (scene.context.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
            scene.context.session!!.debugSubscriber.highlight(BlockPosition(), BlockPosition(), Long.MAX_VALUE - GameTestHighlights.DURATION)
            highlights.prePrepareDraw()
            layers.register(EntityLayer.TranslucentBlocks, null, { scene.events += "glass" })
            layers.register(EntityLayer.SeeThrough, null, { scene.events += "see-through" })
        }) { ChunkBorderRenderer(it.session!!, it) }
        val tail = listOf("see-through", "top", "top text")
        fun order() = scene.events.filter { it != "opaque" && it != "translucent" && it != "outline" }
        scene.frame(false)
        assertEquals(order(), listOf("glass", "water") + tail)
        scene.frame(true)
        assertEquals(order(), listOf("water", "glass", "water", "glass", "water", "glass") + tail)
        scene.context.framebuffer.world.polygonMode = PolygonModes.LINE
        scene.frame(true)
        assertEquals(order(), listOf("glass", "water") + tail)
        scene.manager.unload()
    }

    fun `game test highlight boxes draw after shadows, models and shape outlines and before translucent blocks and terrain`() {
        val scene = gizmoScene(extra = { scene, layers ->
            val highlights = scene.manager.register(GameTestHighlightRenderer(scene.context))
            highlights.registerLayers()
            (scene.context.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
            scene.context.session!!.debugSubscriber.highlight(BlockPosition(), BlockPosition(), Long.MAX_VALUE - GameTestHighlights.DURATION)
            highlights.prePrepareDraw()
            assertEquals(highlights.layers.elements.map { it.layer.priority }.first(), GizmoMesh.PRIORITY)
            layers.register(EntityLayer.Shadow, null, { scene.events += "shadow" })
            layers.register(EntityLayer.Translucent, null, { scene.events += "model" })
            val transient = TransientBlockRenderer(scene.context).apply { registerLayers() }.layers.elements.last().layer
            layers.register(transient, null, { scene.events += "transient" })
            layers.register(EntityLayer.TranslucentBlocks, null, { scene.events += "glass" })
        }) { ChunkBorderRenderer(it.session!!, it) }
        scene.frame(false)
        assertEquals(scene.events, listOf("shadow", "model", "outline", "translucent", "glass", "transient", "water", "top text"))
        assertEquals(scene.records.single().colors.toSet(), setOf(RGBAColor(0, 255, 0, 0x60).rgba))
        scene.manager.unload()
    }

    /** rendering/block-breaking-outline 24: a marker replaced at the same position draws the text of its new relative position. */
    fun `a replaced game test highlight draws its new text`() {
        lateinit var renderer: GameTestHighlightRenderer
        val scene = gizmoScene(DebugEntries.CHUNK_BORDERS, extra = { scene, _ ->
            renderer = scene.manager.register(GameTestHighlightRenderer(scene.context))
            renderer.registerLayers()
            (scene.context.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
        }) { ChunkBorderRenderer(it.session!!, it) }
        val subscriber = scene.context.session!!.debugSubscriber
        subscriber.highlight(BlockPosition(), BlockPosition(), Long.MAX_VALUE - GameTestHighlights.DURATION)
        renderer.prePrepareDraw()
        subscriber.highlight(BlockPosition(), BlockPosition(1, 2, 3), Long.MAX_VALUE - GameTestHighlights.DURATION)
        renderer.prePrepareDraw()
        @Suppress("UNCHECKED_CAST")
        val drawn = GameTestHighlightRenderer::class.java.getFieldOrNull("highlights")!!.get(renderer) as List<GameTestHighlights.Highlight>
        assertEquals(drawn.map { it.text }, listOf("1, 2, 3"))
        scene.manager.unload()
    }

    private inner class GizmoScene(val context: RenderContext, val manager: RendererManager, val layers: List<RenderLayer>) {
        val events = mutableListOf<String>()
        val records = mutableListOf<GizmoDraw>()
        val labels = mutableListOf<LabelDraw>()
        val topTexts = mutableListOf<TopTextDraw>()
        lateinit var targets: TransparencyTargets

        /** One frame of the world pipeline, or with [prepare] a whole frame of the renderer manager: preparation, glyph upload and drawing. */
        fun frame(oit: Boolean, prepare: Boolean = false) {
            context.session!!.profiles.gui.hud.oit = oit
            events.clear()
            records.clear()
            labels.clear()
            topTexts.clear()
            if (prepare) manager.draw() else manager.pipeline.world.draw()
        }
    }

    /** A shape outline, the gizmo renderer [create] makes with the debug [entries] on, then translucent terrain; records every indexed gizmo draw. */
    private fun gizmoScene(vararg entries: ResourceLocation, extra: (GizmoScene, LayerSettings) -> Unit = { _, _ -> }, create: (RenderContext) -> WorldRenderer): GizmoScene {
        val context = context()
        val session = createSession(worldSize = 1)
        session.world.loaded = true
        session::profiles.forceSet(createProfiles())
        context.session = session
        context.camera = Camera(context)
        context::thread.forceSet(Thread.currentThread())
        context::shaders.forceSet(ShaderManager(context))
        context::window.forceSet(DummyWindow())
        context::debug.forceSet(DebugEntryOptions().apply { for (entry in entries) this[entry] = DebugEntryStatus.ALWAYS_ON })
        val dummy = context.system as DummyRenderSystem
        // before the recording buffers: the framebuffer quads are no gizmo draws
        frames(context)
        val manager = RendererManager(context)
        lateinit var scene: GizmoScene
        context::system.forceSet(object : RenderSystem by dummy {
            override val primitives = setOf(PrimitiveTypes.TRIANGLE)
            override fun createTransparencyTargets() = scene.targets
            override fun createVertexBuffer(struct: MeshStruct, data: FloatBuffer, primitive: PrimitiveTypes, index: IntBuffer?, reused: Boolean): VertexBuffer {
                val buffer = DummyVertexBuffer(dummy, struct, data)
                if (index == null) return buffer
                val indices = IntArray(index.remaining()).also { index.duplicate().get(it) }
                return object : VertexBuffer by buffer {
                    override fun draw() = draw(0, indices.size)
                    override fun draw(first: Int, count: Int) {
                        if (!dummy[RenderingCapabilities.DEPTH_TEST]) return run { scene.events += "top" }
                        if (dummy.depth == DepthFunctions.ALWAYS) {
                            if (struct == BillboardTextMeshBuilder.BillboardTextMeshStruct) {
                                val shader = context.shaders.billboardTextShader
                                scene.topTexts += TopTextDraw(dummy.shader.shader === shader, shader.fogged)
                            }
                            return run { scene.events += "top text" }
                        }
                        if (struct == BillboardTextMeshBuilder.BillboardTextMeshStruct) {
                            val shader = context.shaders.billboardTextShader
                            val tints = (first until first + count).map { buffer.data[(indices[it] + 1) * struct.floats - 1].toRawBits() }.distinct()
                            scene.labels += LabelDraw(dummy.shader.shader === shader, shader.tint, shader.fogged, shader.matrix, tints, scene.targets.stage, dummy[RenderingCapabilities.BLENDING], dummy.depthMask, dummy.depth, (context.textures.font as DummyFontTextureArray).written.size)
                            return run { scene.events += "label" }
                        }
                        val colors = (first until first + count step 6).map { buffer.data[(indices[it] + 1) * struct.floats - 1].toRawBits() }
                        scene.records += GizmoDraw(colors, scene.targets.stage, dummy.depthMask, dummy[RenderingCapabilities.BLENDING], dummy[RenderingCapabilities.POLYGON_OFFSET], dummy[RenderingCapabilities.FACE_CULLING], dummy.depth)
                        scene.events += if (colors.any { RGBAColor(it).alpha < 255 }) "translucent" else "opaque"
                    }
                }
            }
        })
        context::renderer.forceSet(manager)
        val layers = manager.register(renderer()).layers
        val outline = shapeOutlineLayer(BlockOutlineRenderer(session, context).apply { registerLayers() })
        layers.register(outline, null, { scene.events += "outline" })
        val gizmos = manager.register(create(context))
        gizmos.registerLayers()
        (gizmos as AsyncRenderer).prepareDrawAsync()
        gizmos.postPrepareDraw()
        layers.register(TranslucentLayer, null, { scene.events += "water" })
        // the gizmo boxes and lines; labels draw in the later see-through phase
        scene = GizmoScene(context, manager, gizmos.layers.elements.map { it.layer }.filter { it.oitPhase < RenderLayer.OitPhase.SEE_THROUGH })
        scene.targets = RecordingTargets(mutableListOf())
        extra(scene, layers)
        manager.pipeline.world.rebuild()
        return scene
    }

    private data class SkyScene(val manager: RendererManager, val dummy: DummyRenderSystem, val draws: MutableList<String>, val sky: SkyRenderer, val body: Mesh, val screen: Mesh)

    /** Lets the renderer manager draw whole frames: the framebuffers present an empty menu and GUI. */
    private fun frames(context: RenderContext) {
        val framebuffer = context.framebuffer
        FramebufferManager::class.java.getFieldOrNull("context")!!.set(framebuffer, context)
        FramebufferManager::class.java.getFieldOrNull("main")!!.set(framebuffer, DummyFramebuffer())
        FramebufferManager::class.java.getFieldOrNull("gui")!!.set(framebuffer, GUIFramebuffer(context).apply { this.framebuffer = DummyFramebuffer(); mesh.load() })
    }

    private data class LabelDraw(val shared: Boolean, val tint: RGBColor, val fogged: Int, val matrix: Mat4f, val tints: List<Int>, val stage: Int, val blending: Boolean, val depthMask: Boolean, val depth: DepthFunctions, val written: Int)

    private data class TopTextDraw(val shared: Boolean, val fogged: Int)

    private data class GizmoDraw(val colors: List<Int>, val stage: Int, val depthMask: Boolean, val blending: Boolean, val polygonOffset: Boolean, val faceCulling: Boolean, val depth: DepthFunctions)

    /** A world with a stubbed sky, a boxes font and recording transparency targets; every draw label goes to [SkyScene.draws]. */
    private fun skyScene(context: RenderContext, session: PlaySession): SkyScene {
        session::profiles.forceSet(createProfiles())
        context.environment = RenderEnvironment.from(session)
        context.profile = session.profiles.rendering
        context::thread.forceSet(Thread.currentThread())
        // glyphs rendered on their first draw queue their page writes for the render thread
        context::queue.forceSet(Queue())
        framebuffers(context)
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        val dummy = context.system as DummyRenderSystem
        val draws = mutableListOf<String>()
        val targets = RecordingTargets(draws)
        context::system.forceSet(object : RenderSystem by dummy {
            override fun createTransparencyTargets() = targets
        })
        val manager = RendererManager(context)
        context::renderer.forceSet(manager)
        val sky = manager.register(SkyRenderer)!!.apply { init(SimpleLatch(0)) }
        context.textures.static.load(null)
        context.textures.static.upload(null)
        val body = Mesh(DummyVertexBuffer(dummy, PositionOnlyMeshStruct)).apply { load() }
        for (name in listOf("dome", "fan", "sunMesh", "stars")) SkyRenderer::class.java.getFieldOrNull(name)!!.set(sky, body)
        SkyRenderer::class.java.getFieldOrNull("moonMeshes")!!.set(sky, List(8) { body })
        val screen = Mesh(DummyVertexBuffer(dummy, PositionOnlyMeshStruct)).apply { load() }
        SkyRenderer::class.java.getFieldOrNull("screen")!!.set(sky, screen)
        // Current revision: begin() must keep the stub meshes.
        SkyRenderer::class.java.getFieldOrNull("revision")!!.set(sky, context.textures.static.revision)
        sky.registerLayers()
        loadFont(context)
        return SkyScene(manager, dummy, draws, sky, body, screen)
    }

    private fun loadFont(context: RenderContext) {
        val bytes = javaClass.getResourceAsStream("/font/boxes.ttf")!!.use { it.readBytes() }
        val definition = TrueTypeFontType.parse(mapOf("file" to "test:boxes.ttf", "shift" to listOf(0.5, 0.25)))
        val font = TrueTypeFontType.load(bytes, definition, DynamicGlyphAtlas(context.textures.font), MissingGlyph.create(null))
        context.font = FontManager(font)
    }

    private class RecordingTargets(private val draws: MutableList<String>) : TransparencyTargets {
        override val cloudUnit = 12
        override val cloudDepthUnit = 13
        override var stage = 0
        override fun clouds(framebuffer: Framebuffer) { draws += "clear clouds" }
        override fun finishClouds(framebuffer: Framebuffer) { draws += "finish clouds" }
        override fun drawClouds() { draws += "cloud blit" }
        override fun bounds(framebuffer: Framebuffer, depth: FloatArray) { stage = 1; draws += "bounds" }
        override fun cull() { stage = 0; draws += "cull" }
        override fun transmittance() { stage = 2; draws += "transmittance" }
        override fun accumulate() { stage = 3; draws += "accumulate" }
        override fun composite(framebuffer: Framebuffer) { stage = 0; draws += "composite" }
        override fun unload() = Unit
    }

    /** The translucent layer [outlines] draws the shape outlines of non-translucent blocks in: its first translucent one. */
    private fun shapeOutlineLayer(outlines: BlockOutlineRenderer): RenderLayer {
        return outlines.layers.elements.map { it.layer }.filter { it.transparency == LayerTransparency.TRANSLUCENT }.minBy { it.priority }
    }

    /** The layer a real [BlockBreakRenderer] draws the breaking overlay of translucent blocks in. */
    private fun translucentDestroyLayer(context: RenderContext): RenderLayer {
        val renderer = BlockBreakRenderer(context, BreakAnimation(emptyArray())).apply { registerLayers() }
        return renderer.layers.elements.map { it.layer }.single { it.transparency == LayerTransparency.TRANSLUCENT }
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
        framebuffer::post.forceSet(PostEffectManager(context))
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
