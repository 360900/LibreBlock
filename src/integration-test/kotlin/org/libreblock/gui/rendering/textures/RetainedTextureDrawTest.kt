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

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.SkyBox
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.FireOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.SimpleOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.SpyglassOverlay
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.post.PostEffectManager
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.renderer.renderer.pipeline.world.WorldRendererPipeline
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.ShaderManager
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.FloatBuffer
import java.nio.IntBuffer

/** Meshes that bake a static texture's layer and uv extent must follow a reload that moves or resizes it. */
@Test(groups = ["textures"])
class RetainedTextureDrawTest {
    /** Takes a unit of [units] for an array colour texture on init and hands it back on delete, as the OpenGL system does */
    private class TrackedFramebuffer(private val delegate: Framebuffer, private val units: TextureUnits?) : Framebuffer by delegate {
        var deletes = 0
        override var textureUnit = -1
            private set

        override fun init() {
            delegate.init()
            if (units != null) textureUnit = units.allocate()
        }

        override fun delete() {
            deletes++
            delegate.delete()
            if (textureUnit >= 0) units?.release(textureUnit)
            textureUnit = -1
        }
    }

    private class TrackedVertexBuffer(private val delegate: VertexBuffer) : VertexBuffer by delegate {
        var unloads = 0

        override fun unload() {
            unloads++
            delegate.unload()
        }
    }

    private class RecordingSystem(private val delegate: DummyRenderSystem, override val zeroToOneDepth: Boolean) : RenderSystem by delegate {
        val framebuffers = mutableListOf<TrackedFramebuffer>()
        val buffers = mutableListOf<TrackedVertexBuffer>()

        override fun createFramebuffer(size: Vec2i, scale: Float, texture: TextureModes?, depth: DepthModes?, stencil: StencilModes?, depthTexture: Boolean, sharedColor: Framebuffer?): Framebuffer {
            return TrackedFramebuffer(delegate.createFramebuffer(size, scale, texture, depth, stencil, depthTexture, sharedColor), if (texture == TextureModes.ARRAY) delegate.textureUnits else null).also { framebuffers += it }
        }

        override fun createVertexBuffer(struct: MeshStruct, data: FloatBuffer, primitive: PrimitiveTypes, index: IntBuffer?, reused: Boolean): VertexBuffer {
            return TrackedVertexBuffer(delegate.createVertexBuffer(struct, data, primitive, index, reused)).also { buffers += it }
        }
    }

    private class Draw(buffer: VertexBuffer, system: DummyRenderSystem) {
        val buffer = buffer as DummyVertexBuffer
        val shader = system.shader.shader
        val framebuffer = system.framebuffer
        val samplers = (shader?.native as? DummyNativeShader)?.samplers.orEmpty().toMap()
    }

    /** Texture [a] starts in a 32x32 array and the unrelated [b] in a 64x64 one. */
    private abstract class Scene(skybox: SkyBox, path: String, zeroToOneDepth: Boolean) {
        val session = SessionTestUtil.createSession(dimension = DimensionProperties(environment = DimensionEnvironment(skybox = skybox)))
        val context = RenderContext::class.java.allocate()
        val dummy = DummyRenderSystem(context)
        val system = RecordingSystem(dummy, zeroToOneDepth)
        private var size = Vec2i(32)
        private var other = 64

        init {
            context::thread.forceSet(Thread.currentThread())
            context::events.forceSet(EventMaster())
            context::system.forceSet(system)
            context.session = session
            context.environment = RenderEnvironment.from(session)
            context.profile = session.profiles.rendering
            context::textures.forceSet(dummy.createTextureManager())
            context::shaders.forceSet(ShaderManager(context))
            context.camera = Camera(context)
            context.textures.static.load(null)
            context.textures.static.upload(null)
        }

        val static = context.textures.static
        val a = static.create(minecraft(path), loader = MemoryLoader { RGBA8Buffer(size) })
        val b = static.create(minecraft("textures/other.png"), loader = MemoryLoader { RGBA8Buffer(Vec2i(other)) })

        init {
            static.load(null)
            static.upload(null)
        }

        fun reload(width: Int, height: Int, second: Int) {
            size = Vec2i(width, height)
            other = second
            static.rebuild(0)
        }

        /** Every vertex samples [a] at its current layer, through a bound sampler, up to [u], [v]. */
        fun checkDraw(draw: Draw, stride: Int, u: Float, v: Float) {
            val data = draw.buffer.data
            val vertices = data.indices step stride
            for (offset in vertices) {
                val id = data[offset + 5].toRawBits()
                assertNotEquals(id, b.shaderId, "vertex ${offset / stride} samples the unrelated texture")
                assertEquals(id, a.shaderId)
                assertEquals(draw.samplers["uImage"], ShaderTextureIds.array(id))
            }
            assertEquals(vertices.map { data[it + 3] }.toSet(), setOf(0.0f, a.transformU(u)))
            assertEquals(vertices.map { data[it + 4] }.toSet(), setOf(0.0f, a.transformV(v)))
        }
    }

    private class OverlayScene(path: String) : Scene(SkyBox.END, path, false) {
        val draws = mutableListOf<Draw>()

        init {
            context.shaders.genericTexture2dShader.load()
            dummy.onDraw = { draws += Draw(it, dummy) }
        }

        fun frame(draw: () -> Unit): DummyVertexBuffer {
            draws.clear()
            draw()
            val drawn = draws.single()
            checkDraw(drawn, 7, 1.0f, 1.0f)
            return drawn.buffer
        }
    }

    private class SkyScene(skybox: SkyBox, path: String, zeroToOneDepth: Boolean = false) : Scene(skybox, path, zeroToOneDepth) {
        val world = TrackedFramebuffer(DummyFramebuffer(Vec2i(32)), null)
        val draws = mutableListOf<Draw>()
        val sessionCamera = session.world.environment.camera
        val sky = SkyRenderer(session, context)

        init {
            val framebuffers = FramebufferManager::class.java.allocate()
            framebuffers::world.forceSet(WorldFramebuffer::class.java.allocate().apply {
                this::polygonMode.forceSet(PolygonModes.FILL)
                this::size.forceSet(Vec2i(32)._0)
                this::scale.forceSet(1.0f)
                this::framebuffer.forceSet(world)
                this::context.forceSet(this@SkyScene.context)
            })
            framebuffers::post.forceSet(PostEffectManager(context))
            context::framebuffer.forceSet(framebuffers)
            context::transparency.forceSet(ImprovedTransparency(context))
            system.viewport = Vec2i(32, 18)
            system.framebuffer = world
            context.textures.loadDefaultTextures()
            dummy.onDraw = { draws += Draw(it, dummy) }
            sky.init(SimpleLatch(0))
            static.load(null)
            static.upload(null)
        }

        private val first = system.buffers.size
        private val meshes = run { sky.postInit(SimpleLatch(0)); system.buffers.size - first }
        private val listeners = context.events.size
        private val pipeline = WorldRendererPipeline(RendererManager(context).apply { register(sky) }).also {
            sky.registerLayers()
            it.rebuild()
        }

        fun frame(rebuild: Boolean): List<Draw> {
            val before = system.buffers.size
            draws.clear()
            pipeline.draw()
            assertEquals(system.buffers.size - before, if (rebuild) meshes else 0, "sky mesh rebuilds")
            assertEquals(context.events.size, listeners, "camera listeners")
            return draws.toList()
        }

        /** The fog option lives in the shared test profiles. */
        fun improved(improved: Boolean, test: () -> Unit) {
            val fog = context.environment.profiles.rendering.fog
            val previous = fog.improved
            fog.improved = improved
            try {
                test()
            } finally {
                fog.improved = previous
            }
        }

        fun unload() {
            sky.unload()
            assertSame(session.world.environment.camera, sessionCamera)
            assertTrue(system.buffers.drop(first).all { it.unloads == 1 }, "sky meshes unloaded once")
            assertTrue(system.framebuffers.all { it.deletes == 1 }, "sky targets deleted once")
        }
    }

    fun `a retained overlay draws the current layer and uv extent`() = with(OverlayScene("textures/overlay.png")) {
        val overlay = object : SimpleOverlay(context) {
            override val texture = a
            override val render = true
        }
        val original = a.shaderId
        assertSame(frame(overlay::draw), frame(overlay::draw))
        // a moves to a new 16x32 array, b takes a layer of the array a left
        reload(16, 16, 32)
        assertEquals(ShaderTextureIds.array(b.shaderId), ShaderTextureIds.array(original))
        assertSame(frame(overlay::draw), frame(overlay::draw))
        reload(8, 16, 32)
        assertEquals(a.transformU(1.0f), 0.5f)
        assertSame(frame(overlay::draw), frame(overlay::draw))
        reload(32, 32, 64)
        assertEquals(a.shaderId, original)
        assertSame(frame(overlay::draw), frame(overlay::draw))
        overlay.unload()
    }

    fun `the fire overlay draws the current layer with an unchanged projection`() = with(OverlayScene("textures/block/fire_1.png")) {
        context::window.forceSet(DummyWindow().apply { size = Vec2i(1920, 1080) })
        val fire = FireOverlay(context)
        assertSame(frame(fire::draw), frame(fire::draw))
        reload(16, 16, 32)
        assertSame(frame(fire::draw), frame(fire::draw))
        fire.unload()
    }

    fun `the spyglass only uploads a border where its scope leaves space`() = with(OverlayScene("textures/misc/spyglass_scope.png")) {
        context::window.forceSet(DummyWindow().apply { size = Vec2i(960, 540) })
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply {
            this::world.forceSet(WorldFramebuffer::class.java.allocate())
        })
        context.textures.loadDefaultTextures()
        static.load(null)
        static.upload(null)
        val renderers = RendererManager(context)
        context::renderer.forceSet(renderers)
        val gui = renderers.register(GUIRenderer)!!
        val scope = SpyglassOverlay(context)
        SpyglassOverlay::class.java.getDeclaredField("scale").apply { isAccessible = true }.setFloat(scope, 1.125f)
        try {
            val first = system.buffers.size
            scope.draw()
            assertEquals(draws.map { it.buffer.indices.size }, listOf(4, 8), "scope and two side quads")
            checkDraw(draws.first(), 7, 1.0f, 1.0f)
            assertEquals(draws.last().samplers["uImage"], ShaderTextureIds.array(context.textures.whiteTexture.texture.shaderId))
            assertEquals(system.buffers.size - first, 2)

            gui.scaledSize = Vec2f(960, 900)
            val before = system.buffers.size
            val scopeBuffer = frame(scope::draw)
            assertEquals(system.buffers.size - before, 1, "only the scope buffer is created")
            assertSame(frame(scope::draw), scopeBuffer)
            assertEquals(system.buffers.size - before, 1, "an unchanged scope keeps its buffer")
            assertEquals(system.buffers[first].unloads, 1, "the old scope was released")
            assertEquals(system.buffers[first + 1].unloads, 1, "the old border was released")
        } finally {
            scope.unload()
        }
    }

    /** rendering/sky 7, rendering/shaders-core 8: both fog routes draw the rebuilt sky meshes once per reload. */
    fun `the sky draws the current layer and uv extent on either fog route`() {
        for (skybox in listOf(SkyBox.END, SkyBox.OVERWORLD)) for (improved in listOf(false, true)) {
            val end = skybox == SkyBox.END
            with(SkyScene(skybox, if (end) "textures/environment/end_sky.png" else "textures/environment/sun.png")) { improved(improved) {
                val vertices = if (end) 36 else 6
                val extent = if (end) 16.0f else 1.0f

                fun drawn(rebuild: Boolean): DummyVertexBuffer {
                    val draws = frame(rebuild)
                    val expected = if (end) listOf(360) else listOf(240, 60, 60)
                    assertEquals(draws.map { it.buffer.data.size }, if (improved) expected + 9 else expected)
                    if (improved) {
                        assertTrue(draws.last().shader is SkyRenderer.BlitShader)
                        assertEquals(draws.last().samplers["uSky"], sky.fogUnit)
                        assertSame(draws.last().framebuffer, world)
                        for (draw in draws.dropLast(1)) assertNotSame(draw.framebuffer, world)
                    } else {
                        for (draw in draws) assertSame(draw.framebuffer, world)
                    }
                    val textured = draws.single { draw -> draw.buffer.data.size == vertices * 10 && (0 until vertices).all { draw.buffer.data[it * 10 + 5].toRawBits() == a.shaderId } }
                    checkDraw(textured, 10, extent, extent)
                    return textured.buffer
                }

                val original = a.shaderId
                assertSame(drawn(false), drawn(false))
                reload(16, 16, 32)
                assertEquals(ShaderTextureIds.array(b.shaderId), ShaderTextureIds.array(original))
                assertSame(drawn(true), drawn(false))
                reload(32, 32, 64)
                assertEquals(a.shaderId, original)
                assertSame(drawn(true), drawn(false))
                reload(16, 32, 64)
                assertEquals(ShaderTextureIds.array(a.shaderId), ShaderTextureIds.array(original))
                assertSame(drawn(true), drawn(false))
                if (improved) assertEquals(system.framebuffers.size, 1)
                unload()
            } }
        }
    }

    /** rendering/shaders-core 42: the blit quad lies at the far plane of the system's clip range, also after a rebuild. */
    fun `the sky blit uses the far depth of either clip range`() {
        for (zeroToOne in listOf(false, true)) with(SkyScene(SkyBox.END, "textures/environment/end_sky.png", zeroToOne)) { improved(true) {
            val far = if (zeroToOne) 0.0f else -1.0f
            fun blit(rebuild: Boolean) {
                val blit = frame(rebuild).last()
                assertTrue(blit.shader is SkyRenderer.BlitShader)
                assertEquals(blit.buffer.data.toList().chunked(3).map { it[2] }, listOf(far, far, far))
            }
            blit(false)
            reload(16, 16, 32)
            blit(true)
            system.viewport = Vec2i(48, 27)
            blit(false)
            assertEquals(system.framebuffers.size, 2)
            assertEquals(system.framebuffers[0].deletes, 1)
            unload()
        } }
    }

    /** The sky target keeps its colour on its own unit of uTextures, which the blit and terrain fog read without a copy; a resize hands the unit back before taking one again */
    fun `the sky target is read on its own texture unit`() = with(SkyScene(SkyBox.OVERWORLD, "textures/environment/sun.png")) { improved(true) {
        val used = system.textureUnits.used
        assertEquals(sky.fogUnit, -1)
        frame(false)
        val unit = sky.fogUnit
        assertTrue(unit >= 0)
        assertEquals(system.framebuffers.single().textureUnit, unit)
        assertEquals(system.textureUnits.used, used + 1)
        system.viewport = Vec2i(48, 27)
        frame(false)
        assertEquals(system.framebuffers.size, 2)
        assertEquals(system.framebuffers[0].textureUnit, -1)
        assertEquals(system.framebuffers[1].textureUnit, sky.fogUnit)
        assertEquals(system.textureUnits.used, used + 1)
        unload()
        assertEquals(sky.fogUnit, -1)
        assertEquals(system.textureUnits.used, used)
    } }

    /** Terrain fog only writes its uniforms when the fog changes, so a resize has to leave them right */
    fun `terrain fog still reads the sky target after a resize`() = with(SkyScene(SkyBox.OVERWORLD, "textures/environment/sun.png")) { improved(true) {
        val low = system.textureUnits.allocate()
        frame(false)
        val native = DummyNativeShader(context)
        val terrain = object : Shader(native) {}
        system.shader += terrain
        terrain.use()
        sky.fog(terrain)
        val unit = sky.fogUnit
        assertEquals(native.samplers["uTextures[$unit]"], unit)

        val samplers = ArrayList<Int>()
        native.onSampler = { _, value -> samplers += value }
        system.viewport = Vec2i(48, 27)
        frame(false)
        assertEquals(sky.fogUnit, unit)
        assertEquals(samplers, emptyList<Int>(), "a sampler that moves makes software renderers compile again")
        assertEquals(native.uints["uFogSky"], unit)

        system.textureUnits.release(low)
        system.viewport = Vec2i(64, 36)
        frame(false)
        assertEquals(sky.fogUnit, low)
        assertEquals(native.uints["uFogSky"], low)
        assertEquals(native.samplers["uTextures[$low]"], low)
        assertEquals(native.samplers["uTextures[$unit]"], 0)
        unload()
        assertEquals(native.uints["uFogSky"], -1)
        assertEquals(native.samplers["uTextures[$low]"], 0)
    } }
}
