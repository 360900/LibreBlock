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

package org.libreblock.gui.rendering

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.client.Client
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReportSection
import org.libreblock.client.crash.ReportedException
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.chat.ChatNarrator
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugShortcuts
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.renderer.renderer.pipeline.world.WorldRendererPipeline
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.ref.WeakReference
import java.lang.reflect.Proxy

@Test(groups = ["rendering_session"], dependsOnGroups = ["rendering", "atlases", "mesher"])
class RenderingSessionTest {

    /** rendering/shaders-core 8, 42; rendering/sky 7: both routes supply the background before transparency, including after a hidden frame. */
    fun `sky clears and draws to the right target on either side of opaque terrain`() {
        val context = RenderTestUtil.context
        assertTrue(context.rendering.runOnRenderThread {
            val system = context.system as DummyRenderSystem
            val world = context.framebuffer.world
            val fog = context.camera.fog.state
            val option = context.environment.profiles.rendering.fog
            val oldImproved = option.improved
            val oldHidden = fog.skipSky
            val oldColor = fog.color
            val oldViewport = system.viewport
            val oldMode = world.polygonMode
            val oldFramebuffer = system.framebuffer
            val oldPolygonMode = system.polygonMode
            val events = mutableListOf<String>()

            // Build a separate pipeline with markers in place of geometry. Rebuild consumes the layer registrations.
            val sky = context.renderer[SkyRenderer]!!
            val pipeline = WorldRendererPipeline(RendererManager(context).apply { register(sky) })
            sky.registerLayers()
            fun geometry(name: String) {
                assertSame(system.framebuffer, world.framebuffer)
                assertEquals(system.polygonMode, world.polygonMode)
                events += name
            }
            sky.layers.register(OpaqueLayer, null, { geometry("opaque") })
            sky.layers.register(TranslucentLayer, null, { geometry("translucent") })
            pipeline.rebuild()
            system.onClear = { buffers ->
                assertEquals(system.clearColor, RGBColor(0x336699).rgba())
                if (system.framebuffer === world.framebuffer) {
                    assertTrue(system.depthMask)
                    assertEquals(buffers.toSet(), setOf(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER))
                    events += "clear main"
                } else {
                    assertEquals(system.framebuffer!!.size, system.viewport)
                    assertEquals(buffers.toList(), listOf(IntegratedBufferTypes.COLOR_BUFFER))
                    events += "clear sky"
                }
            }
            system.onDraw = { buffer ->
                assertEquals(system.polygonMode, PolygonModes.FILL)
                if (system.shader.shader is SkyRenderer.BlitShader) {
                    assertSame(system.framebuffer, world.framebuffer)
                    assertTrue(system[RenderingCapabilities.DEPTH_TEST] && system.depthMask)
                    assertEquals(system.depth, DepthFunctions.GREATER_OR_EQUAL)
                    assertFalse(system[RenderingCapabilities.BLENDING])
                    // The dummy uses the [-1, 1] clip range; -1 maps to reversed window depth zero.
                    assertEquals((buffer as DummyVertexBuffer).data.toList().chunked(3).map { it[2] }, listOf(-1.0f, -1.0f, -1.0f))
                    events += "blit"
                } else {
                    assertFalse(system.depthMask)
                    assertEquals(system.framebuffer === world.framebuffer, !option.improved)
                    if (events.lastOrNull() != "sky") events += "sky"
                }
            }
            fun frame(improved: Boolean, hidden: Boolean, vararg expected: String) {
                option.improved = improved
                fog.skipSky = hidden
                events.clear()
                pipeline.draw()
                assertEquals(events, expected.toList())
            }
            try {
                world.polygonMode = PolygonModes.LINE
                system.viewport = Vec2i(32, 18)
                fog.color = EnvColor.rgb(0x336699)
                frame(false, false, "clear main", "sky", "opaque", "translucent")
                frame(true, false, "clear sky", "sky", "clear main", "opaque", "blit", "translucent")
                frame(true, true, "clear sky", "clear main", "opaque", "translucent")
                frame(false, true, "clear main", "opaque", "translucent")
                system.viewport = Vec2i(48, 27)
                frame(true, false, "clear sky", "sky", "clear main", "opaque", "blit", "translucent")
            } finally {
                system.onDraw = null
                system.onClear = null
                system.framebuffer = oldFramebuffer
                system.polygonMode = oldPolygonMode
                system.viewport = oldViewport
                world.polygonMode = oldMode
                option.improved = oldImproved
                fog.skipSky = oldHidden
                fog.color = oldColor
            }
        })
    }

    /** rendering/shaders-core 25: only geometry uses wireframe. Screen effects, the HUD and the menu backdrop must cover their targets (rendering/post-effects 33–34). */
    fun `wireframe survives presentation without outlining the screen quads`() {
        val context = RenderTestUtil.context
        assertTrue(context.rendering.runOnRenderThread {
            val system = context.system as DummyRenderSystem
            val buffers = context.framebuffer
            val world = buffers.world
            val hud = context.environment.profiles.gui.hud
            val oldMode = world.polygonMode
            val oldOption = hud.oit
            val draws = mutableSetOf<String>()

            fun frame(mode: PolygonModes, blur: Boolean = false) {
                world.polygonMode = mode
                repeat(2) {
                    draws.clear()
                    world.bind()
                    assertEquals(system.polygonMode, mode)
                    buffers.gui.bind()
                    buffers.overWorld = {
                        assertEquals(system.polygonMode, PolygonModes.FILL)
                        draws += "crosshair"
                    }
                    if (blur) buffers.blurMenu()
                    buffers.draw()
                    assertEquals(draws, setOf("world", "crosshair", "gui"))
                    // rendering/terrain 87, rendering/post-effects 36: presentation must not change the transparency path.
                    assertEquals(context.transparency.enabled, hud.oit && mode == PolygonModes.FILL)
                }
            }

            system.onDraw = { buffer ->
                assertEquals(system.polygonMode, PolygonModes.FILL, "screen draw: ${buffer.struct}")
                when (buffer) {
                    world.mesh.buffer -> {
                        // rendering/post-effects 34, 36: the world (including the blurred scene) is already complete.
                        assertFalse(system[RenderingCapabilities.BLENDING])
                        assertFalse(system[RenderingCapabilities.DEPTH_TEST] || system.depthMask)
                        draws += "world"
                    }
                    buffers.gui.mesh.buffer -> {
                        assertTrue(system[RenderingCapabilities.BLENDING])
                        draws += "gui"
                    }
                }
            }
            try {
                for (option in listOf(false, true)) {
                    hud.oit = option
                    frame(PolygonModes.FILL)
                    frame(PolygonModes.LINE)
                    frame(PolygonModes.LINE, blur = true)
                    frame(PolygonModes.LINE)
                    frame(PolygonModes.FILL)
                }
            } finally {
                system.onDraw = null
                world.polygonMode = oldMode
                hud.oit = oldOption
            }
        })
    }

    fun `detaching unloads every play shader once and attaching again works`() {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val session = context.session!!
        val shaders = context.system.shader.toList()
        val map = context.mapDrawer!!
        val smoothing = context.camera.ticker
        smoothing.tick(1.62f, 1.0f)
        val eye = smoothing.eye
        val fov = smoothing.fov

        rendering.detachSession()
        assertEquals(rendererTicks(session), 0, "the detached camera still ticks")

        assertNull(context.session)
        val registered = context.system.shader.toSet()
        val released = shaders.filter { it !in registered }
        assertTrue(released.isNotEmpty())
        for (shader in shaders) {
            val native = shader.native as DummyNativeShader
            assertEquals(native.unloads, if (shader in registered) 0 else 1, "$shader")
            assertFalse(shader !in registered && native.loaded, "$shader")
        }
        assertTrue(map.shader in released)

        rendering.attachSession(session)
        assertSame(context.session, session)
        assertSame(context.camera.ticker, smoothing)
        assertEquals(smoothing.eye, eye)
        assertEquals(smoothing.fov, fov)
        assertEquals(rendererTicks(session), 1)
    }

    private fun rendererTicks(session: PlaySession) = (SessionTicker::class.java.getDeclaredField("renderer").apply { isAccessible = true }.get(session.ticker) as Set<*>).size

    /** The block entity render system holds its session's fog, shaders and ticker, so a static cache of it kept every ended session's world alive. */
    fun `block entity render system is dropped with its session`() {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val session = context.session!!
        var system: BlockEntityRenderSystem? = null
        rendering.runOnRenderThread { system = BlockEntityRenderSystem.of(context).apply { load(); endCube } }
        val previous = WeakReference(system!!)
        val shader = WeakReference(system!!.block)
        assertTrue(system!!.block in context.system.shader.toSet())
        system = null

        rendering.detachSession()
        assertFalse(context.system.shader.any { it === shader.get() })
        rendering.attachSession(session)

        rendering.runOnRenderThread { assertNotSame(BlockEntityRenderSystem.of(context), previous.get()) }
        for (attempt in 0 until 50) {
            if (previous.get() == null && shader.get() == null) break
            System.gc()
            Thread.sleep(20)
        }
        assertNull(previous.get())
        assertNull(shader.get(), "the texture arrays still hold the dropped system's shader")
    }

    /** The camera, skeletal manager and camera input (through fog and matrices), the debug shortcuts and the tutorial's host hold their session; left in place they kept the ended session's world alive on the menus. */
    fun `what holds the session is dropped with it`() {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val session = context.session!!
        context.debugShortcuts = DebugShortcuts(context)
        Tutorial.instance.host = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Tutorial.Host::class.java)) { _, _, _ -> null } as Tutorial.Host
        val camera = context.camera

        rendering.detachSession()
        assertNull(context.debugShortcuts)
        assertNull(Tutorial.instance.host)
        assertTrue(runCatching { context.camera }.isFailure)
        assertTrue(runCatching { context.skeletal }.isFailure)
        assertTrue(runCatching { context.input.cameraInput }.isFailure)
        rendering.attachSession(session)
        assertNotSame(context.camera, camera)
    }

    fun `F3 and C start, release and fire the debug crash hold`() {
        val context = RenderTestUtil.context
        var now = 10_000L
        val shortcuts = DebugShortcuts(context, clock = { now })
        val input = context.input
        val reduced = context.environment.profiles.gui.hud.reducedDebugInfo
        val crashes = ClientCrashes.enabled
        shortcuts.register()
        context.environment.profiles.gui.hud.reducedDebugInfo = true
        ClientCrashes.enabled = false
        try {
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            assertTrue(shortcuts.crash.suppressing(now + 101))
            now += 101
            assertTrue(shortcuts.crashSuppressing())

            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
            shortcuts.tick()
            now += 20_000
            assertNull(runCatching { shortcuts.tick() }.exceptionOrNull())

            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            now += 101
            assertTrue(shortcuts.crashSuppressing())
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            shortcuts.tick()
            now += 20_000
            assertNull(runCatching { shortcuts.tick() }.exceptionOrNull())

            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            now += 101
            assertTrue(shortcuts.crashSuppressing())
            now += 10_001
            val error = runCatching { shortcuts.tick() }.exceptionOrNull()
            assertTrue(error is ReportedException)
            assertEquals((error as ReportedException).report.title, "Manually triggered debug crash")
        } finally {
            ClientCrashes.enabled = crashes
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            context.environment.profiles.gui.hud.reducedDebugInfo = reduced
        }
    }

    fun `F3 and U capture the cull frustum and F3, Shift and U clear it`() {
        val context = RenderTestUtil.context
        val input = context.input
        val frustum = context.camera.frustum
        DebugShortcuts(context).register()
        try {
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_U, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_U, KeyChangeTypes.RELEASE)
            assertTrue(frustum.capturing)
            input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_U, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_U, KeyChangeTypes.RELEASE)
            assertFalse(frustum.capturing)
        } finally {
            input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            frustum.clearCapture()
        }
    }

    fun `a failed profiling archive is queued system speech`() {
        val session = RenderTestUtil.context.session!!
        val shortcuts = DebugShortcuts(RenderTestUtil.context)
        val crashes = ClientCrashes.enabled
        val mode = session.profiles.gui.chat.narrator
        val speaker = session.chat.narrator.speaker
        val spoken = mutableListOf<Pair<String, Boolean>>()
        ClientCrashes.enabled = false
        session.profiles.gui.chat.narrator = NarratorModes.SYSTEM
        session.chat.narrator.speaker = ChatNarrator.Speaker { text, interrupt, _ -> spoken += text to interrupt }
        try {
            DebugShortcuts::class.java.getDeclaredMethod("profilingFailed", Throwable::class.java).apply { isAccessible = true }.invoke(shortcuts, IllegalStateException("full"))
            assertEquals(spoken.map { it.second }, listOf(false))
            assertTrue(spoken.single().first.endsWith("Failed to save profiling archive: java.lang.IllegalStateException: full"))
        } finally {
            ClientCrashes.enabled = crashes
            session.profiles.gui.chat.narrator = mode
            session.chat.narrator.speaker = speaker
        }
    }

    fun `client details list the window surface and the graphics device extensions`() {
        val client = Client::class.java.allocate().apply { this::rendering.forceSet(RenderTestUtil.rendering) }
        val section = CrashReportSection("System Details")
        ClientCrashes.clientDetails(section, client)
        val size = RenderTestUtil.context.window.size
        assertEquals(section["Surface Info"], "FIFO, ${size.x} x ${size.y}")
        assertEquals(section["Graphics Device Extensions"], "GL_dummy_a, GL_dummy_b")
        assertEquals(section["Graphics Device Type"], "OTHER")
        assertEquals(section["Graphics Device Features"], "DeviceFeatures[dxgiSurface=false, wireframeFillMode=false, shaderDrawParameters=false, multiDrawDirectInterleaved=false, multiDrawDirectSeparate=false, multiDrawIndirect=false, drawIndirect=false, nonZeroFirstInstance=false, persistentMapping=false]")
        assertNull(section["Backend failure reason"])
    }

    fun `profiling samples other live task loops and ordered executors`() {
        val queue = Queue()
        ProfilingSources.taskLoop("Probe", queue)
        val executor = ProfilingSources.newSingleThreadExecutor("Probe") { Thread(it, "Probe") }
        try {
            val profiled = profile(listOf(cpuTicks(100, 900), cpuTicks(125, 975), cpuTicks(175, 1000)), listOf(1_000_000L, 1_000_002L, 1_000_004L))
            val loops = profiled.metrics["client/metrics/event-loops.csv"]!!.split("\r\n").first().split(',').toSet()
            assertTrue("Client-pending-tasks" in loops)
            assertTrue("Probe-pending-tasks" in loops)
            val executors = profiled.metrics["client/metrics/consecutive-executors.csv"]!!.split("\r\n").first().split(',').toSet()
            assertTrue("Probe-queue-size" in executors)
        } finally {
            executor.shutdownNow()
        }
    }

    /** One reading of every CPU's tick counters in OSHI's order: user, nice, system, idle, IO wait, IRQ, soft IRQ, steal. */
    private fun cpuTicks(user: Long, idle: Long, iowait: Long = 0L) = Array(Runtime.getRuntime().availableProcessors()) { longArrayOf(user, 0L, 0L, idle, iowait, 0L, 0L, 0L) }

    private class Profiled(val startReads: Int, val reads: Int, val metrics: Map<String, String>) {
        val cpu get() = metrics["client/metrics/cpu.csv"]!!.split("\r\n")
    }

    private fun cpuRow(frame: Int, load: String) = (listOf("$frame") + List(Runtime.getRuntime().availableProcessors()) { load }).joinToString(",")

    /** Starts a capture with F3 + L, the tick counters reading [readings] one after another, then runs one frame per wall clock time in [walls]. */
    private fun profile(readings: List<Array<LongArray>>, walls: List<Long>): Profiled {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val queue = ArrayDeque(readings)
        var reads = 0
        var wall = walls.first()
        val shortcuts = DebugShortcuts(context, cpuTicks = { reads++; queue.removeFirst() }, wall = { wall })
        val previous = context.debugShortcuts
        val world = context.session!!.world
        val loaded = world.loaded
        rendering.runOnRenderThread { shortcuts.register() }
        assertEquals(reads, 0)
        var result: Profiled? = null
        rendering.runOnRenderThread {
            try {
                world.loaded = true
                context.debugShortcuts = shortcuts
                context.input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
                context.input.simulate(KeyCodes.KEY_L, KeyChangeTypes.PRESS)
                context.input.simulate(KeyCodes.KEY_L, KeyChangeTypes.RELEASE)
                context.input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
                val capture = shortcuts.capture!!
                val startReads = reads
                for (frameWall in walls) {
                    wall = frameWall
                    shortcuts.profilingFrameStart(System.nanoTime())
                    context.renderer.draw()
                    shortcuts.profilingFrameEnd(System.nanoTime(), null)
                }
                result = Profiled(startReads, reads, capture.metrics())
            } finally {
                context.debugShortcuts = previous
                world.loaded = loaded
            }
        }
        return result!!
    }

    /** The tick readings, per CPU: 10 % busy since boot at the capture start, then 25 % busy from the capture start to frame 1, then 50 % busy (IO wait counting as idle) up to the re-read. */
    fun `F3 and L reads the cpu load at the first sample and takes the extract samples during extraction`() {
        val cpus = Runtime.getRuntime().availableProcessors()
        val profiled = profile(listOf(cpuTicks(100, 900), cpuTicks(125, 975), cpuTicks(175, 1000, 25)), listOf(1_000_000L, 1_000_501L, 1_000_502L))
        assertEquals(profiled.startReads, 1, "the baseline is read when the capture starts")
        assertEquals(profiled.reads, 3, "read at frame 1, not at 501 ms, again past 501 ms")
        assertEquals(profiled.cpu.first().split(',').toSet(), setOf("@tick") + (0 until cpus).map { "cpu#$it" })
        assertEquals(profiled.cpu.drop(1), listOf(cpuRow(1, "25.0"), cpuRow(2, "25.0"), cpuRow(3, "50.0"), ""))
        val dispatching = profiled.metrics["client/metrics/chunk_rendering_dispatching.csv"]!!.split("\r\n")
        assertEquals(dispatching.first().split(',').toSet(), setOf("@tick", "freeBufferCount", "compileQueueSize"))
        assertEquals(profiled.metrics["client/metrics/gpu.csv"]!!.split("\r\n").map { it.substringBefore(',') }, listOf("@tick", "1", "2", "3", ""))
    }

    /**
     * Frame 1 reads the same ticks as the capture start: nothing is sampled and frame 2 reads again (25 % since the start).
     * The re-read past 501 ms sees no advance either, so frame 3 keeps 25 %; the next re-read measures from the frame 2 reading (75 %).
     */
    fun `a cpu read without advanced ticks keeps the previous load or waits for the first one`() {
        val start = cpuTicks(100, 900)
        val second = cpuTicks(125, 975)
        val profiled = profile(listOf(start, start, second, second, cpuTicks(200, 1000)), listOf(1_000_000L, 1_000_001L, 1_000_503L, 1_001_005L))
        assertEquals(profiled.reads, 5, "the baseline, frame 1, frame 2, then the re-reads at frames 3 and 4")
        assertEquals(profiled.cpu.drop(1), listOf(cpuRow(2, "25.0"), cpuRow(3, "25.0"), cpuRow(4, "75.0"), ""))
    }

    /** A world load failing at any step throws its own error, the undo of the half prepared session raises none (a skeletal manager or camera not created yet), the session, ticking until it is released, no longer reads the camera, and the next attach works. */
    fun `a failing attach keeps its error and undoes the half prepared session`() {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val session = context.session!!
        rendering.detachSession()
        var total = 0
        rendering.attachSession(session) { total++; false }
        rendering.detachSession()
        try {
            assertTrue(total > 2)
            for (failing in 1..total) {
                val error = IllegalStateException("broken step $failing")
                var steps = 0
                val thrown = runCatching { rendering.attachSession(session) { if (++steps == failing) throw error; false } }.exceptionOrNull()
                assertSame(thrown, error, "step $failing of $total: ${thrown?.stackTraceToString()}")
                assertEquals(error.suppressed.map { it.toString() }, emptyList<String>(), "step $failing of $total")
                assertNull(context.session)
                assertNull(context.preparing)
                assertNull(context.cameraOrNull)
                assertNull(context.skeletalOrNull)
                session.world.environment.camera()
                assertTrue(rendering.runOnRenderThread {}, "the render loop stopped")
            }
        } finally {
            if (context.session == null) rendering.attachSession(session)
        }
        assertSame(context.session, session)
    }
}
