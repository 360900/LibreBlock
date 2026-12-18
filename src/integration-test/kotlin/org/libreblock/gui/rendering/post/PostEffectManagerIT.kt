/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.stubOverlay
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.FramebufferState
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.AttachmentStates
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthAttachment
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilAttachment
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureAttachment
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.ByteBuffer

@Test(groups = ["rendering_post"], dependsOnGroups = ["rendering"])
class PostEffectManagerIT {

    /** The spectator effect key is not read while an overlay is open. */
    fun `the spectator effect key does nothing under the loading overlay`() {
        val input = InputTestUtil.create()
        val context = input.context
        context::input.forceSet(input)
        val session = createSession()
        context.session = session
        PostEffectManager(context).init()
        val effect = session.camera.effect
        effect.choose(minecraft("creeper"))

        input.stubOverlay(true)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertTrue(effect.active)

        input.stubOverlay(false)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertFalse(effect.active)
    }

    private class TestTexture(override val size: Vec2i) : TextureAttachment {
        override val mode = TextureModes.NEAREST
        override val state = AttachmentStates.GENERATED
        val draws = mutableListOf<String>()

        override fun init() = Unit
        override fun unload() = Unit
    }

    private class TestDepth(override val size: Vec2i) : DepthAttachment {
        override val mode = DepthModes.DEPTH32F
        override val state = AttachmentStates.GENERATED
        val data = FloatArray(size.x * size.y)

        override fun init() = Unit
        override fun unload() = Unit
    }

    private class TestFramebuffer(
        override val size: Vec2i,
        override val texture: TestTexture?,
        override val depth: TestDepth?,
        override var scale: Float = 1.0f,
    ) : Framebuffer {
        override val state = FramebufferState.COMPLETE
        override val stencil: StencilAttachment? = null
        var deleted = false

        override fun init() = Unit
        override fun delete() {
            deleted = true
        }

        override fun bindTexture() = Unit
    }

    private data class Created(val framebuffer: TestFramebuffer, val depthTexture: Boolean, val sharedColor: Framebuffer?)

    private class ProbeTarget(
        override val size: Vec2i,
        override val depth: Boolean,
        val depthData: FloatArray = FloatArray(size.x * size.y),
    ) : PostRenderTarget

    private class RecordingBackend : PostBackend {
        class Program(val pass: PostPass) : PostProgram

        val drawn = mutableListOf<PostPass>()
        val integrated = mutableListOf<Pair<Framebuffer, Framebuffer>>()
        val sampledDepths = mutableListOf<Float>()

        override fun createTarget(size: Vec2i, depth: Boolean): PostRenderTarget = ProbeTarget(size, depth)

        override fun clear(target: PostRenderTarget, color: FloatArray) = Unit

        override fun loadTexture(location: ResourceLocation): PostSampled = ProbeTarget(Vec2i(16, 16), false)

        override fun compile(pass: PostPass): PostProgram = Program(pass)

        override fun draw(program: PostProgram, output: PostRenderTarget, samplers: List<PostSampler>, blocks: Map<String, ByteBuffer>, blend: PostBlend) {
            drawn += (program as Program).pass
            for (sampler in samplers) {
                if (!sampler.depth) continue
                sampledDepths += (sampler.source as? ProbeTarget)?.depthData?.firstOrNull() ?: 0.0f
            }
        }

        override fun integrateDepth(target: Framebuffer, source: Framebuffer) {
            integrated += target to source
            val destination = (target as? TestFramebuffer)?.depth?.data ?: return
            val origin = (source as? TestFramebuffer)?.depth?.data ?: return
            for (index in origin.indices) {
                val depth = origin[index]
                if (depth != 0.0f) destination[index] = depth
            }
        }
    }

    private class DepthScene {
        val context = RenderContext::class.java.allocate()
        val dummy = DummyRenderSystem(context)
        val color = TestTexture(Vec2i(4, 4))
        val world = TestFramebuffer(Vec2i(4, 4), color, TestDepth(Vec2i(4, 4)))
        val created = mutableListOf<Created>()
        val events = mutableListOf<String>()
        val post: PostEffectManager

        init {
            val system = object : RenderSystem by dummy {
                override fun createFramebuffer(size: Vec2i, scale: Float, texture: TextureModes?, depth: DepthModes?, stencil: StencilModes?, depthTexture: Boolean, sharedColor: Framebuffer?): Framebuffer {
                    val color = (sharedColor as? TestFramebuffer)?.texture ?: TestTexture(size)
                    val framebuffer = TestFramebuffer(size, color, depth?.let { TestDepth(size) }, scale)
                    created += Created(framebuffer, depthTexture, sharedColor)
                    return framebuffer
                }
            }
            context::system.forceSet(system)
            post = PostEffectManager(context)
            val worldFramebuffer = WorldFramebuffer::class.java.allocate().apply {
                this::polygonMode.forceSet(PolygonModes.FILL)
                this::size.forceSet(Vec2i(4, 4)._0)
                this::scale.forceSet(1.0f)
                this::framebuffer.forceSet(world)
                this::context.forceSet(context)
            }
            context::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply {
                this::world.forceSet(worldFramebuffer)
                this::post.forceSet(post)
            })
            dummy.onClear = { buffers ->
                if (IntegratedBufferTypes.DEPTH_BUFFER in buffers) events += if (dummy.framebuffer === world) "clear main" else "clear separate"
            }
        }

        fun draw(label: String, depth: Float = 0.0f) {
            val framebuffer = dummy.framebuffer as TestFramebuffer
            framebuffer.depth?.data?.fill(depth)
            framebuffer.texture!!.draws += label
            events += if (framebuffer === world) "$label main" else "$label separate"
        }

        fun mainTarget() = ProbeTarget(world.size, true, world.depth!!.data)
    }

    private val probe = minecraft("depth_probe")
    private val probeJson = """{"targets": {"probe": {"persistent": true}}, "passes": [{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": [{"sampler_name": "In", "target": "minecraft:main", "use_depth_buffer": true}], "output": "probe", "uniforms": {"BlitConfig": [{"type": "vec4", "value": [1, 1, 1, 1]}]}}]}"""

    private fun source(path: ResourceLocation): String? = if (path == ResourceLocation(probe.namespace, "post_effect/${probe.path}.json")) probeJson else null

    private fun PostEffectManager.inject(field: String, value: Any) = PostEffectManager::class.java.getDeclaredField(field).apply { isAccessible = true }.set(this, value)

    private fun DepthScene.applyProbe(backend: RecordingBackend): PostEffects {
        val effects = PostEffects(backend, ::source)
        effects.apply(listOf(probe), Vec2i(4, 4))
        assertTrue(effects.applied.isNotEmpty())
        post.inject("backend", backend)
        post.inject("effects", effects)
        return effects
    }

    @Test
    fun `hand and always on top draw into the shared world colour with their own depth targets`() {
        val scene = DepthScene()
        scene.post.drawHand { scene.draw("hand") }
        assertEquals(scene.events, listOf("clear main", "hand main"))
        assertEquals(scene.color.draws, listOf("hand"))

        val backend = RecordingBackend()
        val effects = scene.applyProbe(backend)

        scene.events.clear()
        scene.post.drawHand { scene.draw("hand", 0.75f) }
        assertEquals(scene.events, listOf("clear separate", "hand separate"))
        assertEquals(scene.color.draws, listOf("hand", "hand"))
        assertSame(scene.dummy.framebuffer, scene.world)
        val hand = scene.created.single()
        assertTrue(hand.depthTexture)
        assertSame(hand.sharedColor, scene.world)
        assertSame(hand.framebuffer.texture, scene.color)
        assertNotSame(hand.framebuffer.depth, scene.world.depth)
        assertSame(backend.integrated.single().first, scene.world)
        assertSame(backend.integrated.single().second, hand.framebuffer)
        assertTrue(scene.world.depth!!.data.all { it == 0.75f })

        val globals = PostGlobals.pack(Vec3d.EMPTY, 0.0f, 0.0f, Vec2i(4, 4), 5, false)
        effects.run(scene.mainTarget(), globals)
        assertEquals(backend.drawn.map { it.fragment }, listOf(minecraft("post/blit")))
        assertEquals(backend.sampledDepths, listOf(0.75f), "the real chain samples the depth integrated from the hand target")

        scene.events.clear()
        scene.post.drawOnTop { scene.draw("top", 0.25f) }
        assertEquals(scene.events, listOf("clear separate", "top separate"))
        assertEquals(scene.color.draws, listOf("hand", "hand", "top"))
        assertSame(scene.dummy.framebuffer, scene.world)
        val top = scene.created.last()
        assertEquals(scene.created.size, 2)
        assertTrue(top.depthTexture)
        assertSame(top.sharedColor, scene.world)
        assertSame(top.framebuffer.texture, scene.color)
        assertNotSame(top.framebuffer.depth, hand.framebuffer.depth)
        assertSame(backend.integrated.last().second, top.framebuffer)
        assertTrue(scene.world.depth!!.data.all { it == 0.25f })

        scene.events.clear()
        scene.post.drawHand { scene.draw("hand", 0.5f) }
        assertEquals(scene.created.size, 2, "the hand depth target is reused while the world colour, size and scale stay the same")
        assertEquals(scene.color.draws, listOf("hand", "hand", "top", "hand"))
        assertSame(backend.integrated.last().second, hand.framebuffer)
        assertTrue(scene.world.depth!!.data.all { it == 0.5f })

        effects.apply(emptyList(), Vec2i(4, 4))
        scene.post.beginWorld()
        assertTrue(effects.applied.isEmpty())
    }

    @Test
    fun `depth targets follow the world framebuffer scale`() {
        val scene = DepthScene()
        val backend = RecordingBackend()
        scene.applyProbe(backend)

        scene.post.drawHand { scene.draw("hand", 0.5f) }
        val first = scene.created.single()
        assertEquals(first.framebuffer.scale, 1.0f)

        scene.world.scale = 0.5f
        scene.post.drawHand { scene.draw("hand", 0.25f) }
        assertEquals(scene.created.size, 2)
        assertTrue(first.framebuffer.deleted)
        val scaled = scene.created.last()
        assertEquals(scaled.framebuffer.scale, 0.5f)
        assertFalse(scaled.framebuffer.deleted)
        assertSame(scaled.sharedColor, scene.world)
        assertSame(backend.integrated.last().second, scaled.framebuffer)
        assertTrue(scene.world.depth!!.data.all { it == 0.25f })
    }
}
