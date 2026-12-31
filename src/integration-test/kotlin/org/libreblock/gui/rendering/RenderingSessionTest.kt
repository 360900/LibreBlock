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
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.client.Client
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReportSection
import org.libreblock.client.crash.ReportedException
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.chat.ChatNarrator
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.shader.ChunkShader
import org.libreblock.gui.rendering.chunk.shader.TerrainShader
import org.libreblock.gui.rendering.debug.WorldDebugRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugCrash
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugFormat
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugShortcuts
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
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
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.shader.DummyShaderManagement
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.FrameTicks
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.packets.c2s.play.block.BlockNbtC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityNbtC2SP
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.title.ReloadOverlay
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Proxy
import kotlin.concurrent.thread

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
            val loaded = context.session!!.world.loaded
            context.session!!.world.loaded = true
            buffers.worldDrawn = true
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
                context.session!!.world.loaded = loaded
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

        context.framebuffer.world.polygonMode = PolygonModes.LINE
        rendering.detachSession()
        assertEquals(rendererTicks(session), 0, "the detached camera still ticks")
        assertEquals(context.framebuffer.world.polygonMode, PolygonModes.FILL)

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

    fun `joining hands every shader to the driver and loads them once it is done, with frames in between`() {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val session = context.session!!
        val shaders = context.system.shader as DummyShaderManagement
        rendering.detachSession()

        val compiled = LinkedHashSet<NativeShader>()
        val early = ArrayList<DummyNativeShader>()
        var polls = 0
        var first = 0L
        var last = 0L
        shaders.onLoad = { if (it in compiled && polls < 4) early += it }
        shaders.onCompile = {
            assertEquals((it as DummyNativeShader).prepares, 1)
            assertEquals(it.loads, 0)
            compiled += it
        }
        shaders.onCompiling = {
            last = context.renderStats.totalFrames
            if (polls == 0) first = last
            ++polls < 4
        }
        try {
            rendering.attachSession(session)
        } finally {
            shaders.onLoad = null
            shaders.onCompile = null
            shaders.onCompiling = null
        }
        assertEquals(polls, 4)
        assertTrue(early.isEmpty(), "loaded before the driver was done: ${early.size}")
        assertTrue(last - first >= 2, "no frames while waiting: $first to $last")
        val terrain = context.system.shader.filter { it is TerrainShader || it is ChunkShader }
        assertTrue(terrain.size >= 5, "$terrain")
        for (shader in terrain + BlockEntityRenderSystem.of(context).block + context.skeletal.shader) {
            assertTrue(shader.native in compiled, "$shader")
            assertEquals((shader.native as DummyNativeShader).loads, 1, "$shader")
        }
    }

    fun `a cancelled join takes its shaders back from the driver before the next one`() {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val session = context.session!!
        val shaders = context.system.shader as DummyShaderManagement
        rendering.detachSession()
        val before = shaders.toSet()
        var compiled = 0
        val left = ArrayList<Int>()
        shaders.onCompile = { compiled++ }
        shaders.onCancel = { left += (shaders.toSet() - before - context.framebuffer.world.persistentShaders()).size }
        try {
            repeat(2) {
                compiled = 0
                assertFalse(rendering.attachSession(session, cancelled = { compiled > 0 }))
                assertNull(context.preparing)
            }
            assertEquals(left, listOf(0, 0))
            assertTrue(shaders.takeUnloaded().isEmpty(), "the next join would compile the shaders of this one")
        } finally {
            shaders.onCompile = null
            shaders.onCancel = null
            rendering.attachSession(session)
        }
        assertSame(context.session, session)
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

    fun `what holds the session is dropped with it`() {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val session = context.session!!
        val shortcuts = context.debugShortcuts!!
        rendering.runOnRenderThread {
            f3(KeyCodes.KEY_L)
            assertNotNull(shortcuts.capture)
        }
        Tutorial.instance.host = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Tutorial.Host::class.java)) { _, _, _ -> null } as Tutorial.Host
        val camera = context.camera

        rendering.detachSession()
        assertSame(context.debugShortcuts, shortcuts)
        assertNull(shortcuts.capture)
        assertNull(Tutorial.instance.host)
        assertTrue(runCatching { context.camera }.isFailure)
        assertTrue(runCatching { context.skeletal }.isFailure)
        assertTrue(runCatching { context.input.cameraInput }.isFailure)
        rendering.attachSession(session)
        assertNotSame(context.camera, camera)
    }

    /**
     * Runs [test] on the render thread, so the client ticks do not see its fake crash clock, with crashes thrown instead of stored; then releases [keys].
     * [test] installs a crash hold with its clock in place of the input's own, which comes back afterwards.
     */
    private fun crashHold(vararg keys: KeyCodes, test: (install: (clock: () -> Long) -> DebugCrash) -> Unit) {
        val context = RenderTestUtil.context
        val input = context.input
        val original = input.debugCrash
        assertTrue(context.rendering.runOnRenderThread {
            val crashes = ClientCrashes.enabled
            ClientCrashes.enabled = false
            try {
                test { clock -> DebugCrash(input, clock).also { input::debugCrash.forceSet(it) } }
            } finally {
                for (key in keys) input.simulate(key, KeyChangeTypes.RELEASE)
                input::debugCrash.forceSet(original)
                ClientCrashes.enabled = crashes
            }
        })
    }

    fun `F3 and C start, release and fire the debug crash hold`() = crashHold(KeyCodes.KEY_C, KeyCodes.KEY_F3) { install ->
        val context = RenderTestUtil.context
        var now = 10_000L
        val crash = install { now }
        val input = context.input
        val reduced = context.environment.profiles.gui.hud.reducedDebugInfo
        context.environment.profiles.gui.hud.reducedDebugInfo = true
        try {
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            assertTrue(crash.hold.suppressing(now + 101))
            now += 101
            assertTrue(crash.suppressing())

            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
            crash.tick()
            now += 20_000
            assertNull(runCatching { crash.tick() }.exceptionOrNull())

            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            now += 101
            assertTrue(crash.suppressing())
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            crash.tick()
            now += 20_000
            assertNull(runCatching { crash.tick() }.exceptionOrNull())

            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            now += 101
            assertTrue(crash.suppressing())
            now += 10_001
            val error = runCatching { crash.tick() }.exceptionOrNull()
            assertTrue(error is ReportedException)
            assertEquals((error as ReportedException).report.title, "Manually triggered debug crash")
        } finally {
            context.environment.profiles.gui.hud.reducedDebugInfo = reduced
        }
    }

    fun `the debug crash hold advances with game ticks, not the GUI draw, at most ten per frame`() = crashHold(KeyCodes.KEY_C, KeyCodes.KEY_F3) { install ->
        val context = RenderTestUtil.context
        val input = context.input
        val ticker = context.session!!.ticker
        var calls = 0
        var now = 10_000L
        val crash = install {
            calls++
            now
        }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
        now += 101
        assertTrue(crash.suppressing())
        calls = 0
        val gui = context.renderer[GUIRenderer]!!.gui
        val guiTicks = GUIManager::class.java.getDeclaredField("ticks").apply { isAccessible = true }
        val previousGuiTicks = guiTicks.get(gui)
        try {
            // A fresh GUI timer is due for one tick on its first draw.
            guiTicks.set(gui, FrameTicks())
            gui.drawAsync()
        } finally {
            guiTicks.set(gui, previousGuiTicks)
        }
        assertEquals(calls, 0, "the GUI draw ticked the crash hold")

        val tickGame = RenderLoop::class.java.getDeclaredMethod("tickGame", Long::class.javaPrimitiveType).apply { isAccessible = true }
        val registered = SessionTicker::class.java.getDeclaredField("registered").apply { isAccessible = true }
        val timer = TickTimer.GAME
        val last = TickTimer::class.java.getDeclaredField("last").apply { isAccessible = true }
        val residual = TickTimer::class.java.getDeclaredField("residual").apply { isAccessible = true }
        val target = TickTimer::class.java.getDeclaredField("target").apply { isAccessible = true }
        val delta = TickTimer::class.java.getDeclaredField("delta").apply { isAccessible = true }
        val previousRegistered = ticker.driving
        val previousTime = last.getLong(timer)
        val previousResidual = timer.residual
        val previousTarget = timer.target
        val previousDelta = timer.delta
        val previousTicks = ClientCrashes.ticks
        try {
            for (driving in listOf(false, true)) {
                registered.setBoolean(ticker, driving)
                last.setLong(timer, 0L)
                residual.setFloat(timer, 0f)
                calls = 0
                tickGame.invoke(context.rendering.loop!!, 1_000L)
                assertEquals(calls, 10, "driving=$driving game ticks")
            }
        } finally {
            registered.setBoolean(ticker, previousRegistered)
            last.setLong(timer, previousTime)
            residual.setFloat(timer, previousResidual)
            target.setFloat(timer, previousTarget)
            delta.setFloat(timer, previousDelta)
            ClientCrashes.ticks = previousTicks
        }
    }

    fun `C held before F3 starts the crash hold at the F3 press without a repeat`() = crashHold(KeyCodes.KEY_F3, KeyCodes.KEY_C) { install ->
        val input = RenderTestUtil.context.input
        var now = 10_000L
        val crash = install { now }
        var toggles = 0
        val toggle = input.onDebugOverlayToggle
        input.onDebugOverlayToggle = { toggles++ }
        try {
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            assertFalse(crash.hold.suppressing(now + 101))
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            now += 101
            assertTrue(crash.suppressing())
            // the hold marks F3 as used as a modifier, so its release does not toggle the overlay
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            assertFalse(crash.suppressing())
            assertEquals(toggles, 0)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            assertEquals(toggles, 1)
        } finally {
            input.onDebugOverlayToggle = toggle
        }
    }

    fun `a key event without both crash keys held cancels the hold at once`() = crashHold(KeyCodes.KEY_C, KeyCodes.KEY_F3) { install ->
        val input = RenderTestUtil.context.input
        var now = 10_000L
        val crash = install { now }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
        now += 500
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)
        assertTrue(crash.suppressing(), "another key with both still held keeps it")
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
        assertFalse(crash.hold.suppressing(now + 5_000), "cancelled by the release itself, before any tick")
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
        now += 101
        assertTrue(crash.suppressing(), "the press starts a new hold")
    }

    fun `a running crash hold swallows F3 and F6 and the other chords`() = crashHold(KeyCodes.KEY_C, KeyCodes.KEY_F3) { install ->
        val context = RenderTestUtil.context
        val input = context.input
        val gui = context.renderer[GUIRenderer]!!.gui
        var now = 10_000L
        val crash = install { now }
        val tooltips = ContainerGUIManager.advancedTooltips
        val refreshes = intArrayOf(0)
        val refresh = { refreshes[0]++; Unit }
        input.addDebugActionsListener(refresh)
        try {
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            // the press copies the location, a debug action; the hold start itself adds none
            val afterStart = refreshes[0]
            assertEquals(afterStart, 1)
            assertTrue(input.debugModifierUsed)
            // the key repeat comes after the repeat delay: the running hold swallows the repeated chords
            now += 101
            input.simulate(KeyCodes.KEY_C, KeyChangeTypes.REPEAT)
            input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.REPEAT)
            assertEquals(refreshes[0], afterStart)
            assertTrue(input.debugModifierUsed)
            context.rendering.runOnRenderThread {
                input.simulate(KeyCodes.KEY_F6, KeyChangeTypes.PRESS)
                input.simulate(KeyCodes.KEY_F6, KeyChangeTypes.RELEASE)
                input.simulate(KeyCodes.KEY_H, KeyChangeTypes.PRESS)
                input.simulate(KeyCodes.KEY_H, KeyChangeTypes.RELEASE)
            }
            assertTrue(gui.screens.none { it is DebugOptionsScreen }, gui.screens.toString())
            assertEquals(ContainerGUIManager.advancedTooltips, tooltips)
        } finally {
            input.removeDebugActionsListener(refresh)
            ContainerGUIManager.advancedTooltips = tooltips
            context.rendering.runOnRenderThread { if (gui.screens.any { it is DebugOptionsScreen }) gui.clear() }
        }
    }

    fun `F3 and U capture the cull frustum and F3, Shift and U clear it`() = assertTrue(RenderTestUtil.rendering.runOnRenderThread {
        val context = RenderTestUtil.context
        val input = context.input
        val frustum = context.camera.frustum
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
    })

    fun `chunk debug chords toggle their render state`() = assertTrue(RenderTestUtil.rendering.runOnRenderThread {
        val context = RenderTestUtil.context
        val input = context.input
        val debug = context.debug
        val session = context.session!!
        val rendering = context.environment.profiles.rendering
        val entries = mapOf(KeyCodes.KEY_E to DebugEntries.CHUNK_SECTION_PATHS, KeyCodes.KEY_O to DebugEntries.CHUNK_SECTION_OCTREE)
        val visibility = DebugEntries.CHUNK_SECTION_VISIBILITY
        val debugProfile = debug.json()
        val oldFog = rendering.fog.enabled
        val oldCulling = rendering.performance.smartCulling
        val oldPolygon = context.framebuffer.world.polygonMode
        val overlay = debug.overlayVisible
        val bindings = session.profiles.controls.bindings
        val debugModifier = BindingsManager.DEBUG_MODIFIER
        val oldModifier = bindings[debugModifier]
        val narratorMode = session.profiles.gui.chat.narrator
        val speaker = session.chat.narrator.speaker
        val spoken = mutableListOf<String>()
        session.profiles.gui.chat.narrator = NarratorModes.SYSTEM
        session.chat.narrator.speaker = ChatNarrator.Speaker { text, _, _ -> spoken += text }
        fun chord(code: KeyCodes, shift: KeyCodes? = null, modifier: KeyCodes = KeyCodes.KEY_F3) {
            shift?.let { input.simulate(it, KeyChangeTypes.PRESS) }
            input.simulate(modifier, KeyChangeTypes.PRESS)
            input.simulate(code, KeyChangeTypes.PRESS)
            input.simulate(code, KeyChangeTypes.RELEASE)
            input.simulate(modifier, KeyChangeTypes.RELEASE)
            shift?.let { input.simulate(it, KeyChangeTypes.RELEASE) }
            assertEquals(debug.overlayVisible, overlay)
        }
        try {
            chord(KeyCodes.KEY_F)
            assertEquals(rendering.fog.enabled, !oldFog)
            chord(KeyCodes.KEY_F)
            assertEquals(rendering.fog.enabled, oldFog)

            assertNull(context.debugShortcuts?.capture)
            chord(KeyCodes.KEY_L)
            assertNotNull(context.debugShortcuts?.capture)
            assertEquals(rendering.performance.smartCulling, oldCulling)
            context.debugShortcuts?.cancelProfiling()

            for (shift in listOf(KeyCodes.KEY_LEFT_SHIFT, KeyCodes.KEY_RIGHT_SHIFT)) {
                chord(KeyCodes.KEY_L, shift)
                assertEquals(rendering.performance.smartCulling, oldCulling)
                assertNotNull(context.debugShortcuts?.capture)
                context.debugShortcuts?.cancelProfiling()
            }
            chord(KeyCodes.KEY_K)
            assertEquals(rendering.performance.smartCulling, !oldCulling)
            spoken.clear()
            chord(KeyCodes.KEY_K)
            assertEquals(rendering.performance.smartCulling, oldCulling)
            assertNull(context.debugShortcuts?.capture)
            assertTrue(spoken.any { "Smart culling: " in it && "$oldCulling" in it }, spoken.toString())

            debug[visibility] = DebugEntryStatus.NEVER
            spoken.clear()
            chord(KeyCodes.KEY_V)
            assertEquals(debug[visibility], DebugEntryStatus.NEVER)
            assertTrue(spoken.any { "protocol ${session.version.protocolId}" in it }, spoken.toString())
            spoken.clear()
            chord(KeyCodes.KEY_V, KeyCodes.KEY_RIGHT_SHIFT)
            assertEquals(debug[visibility], DebugEntryStatus.NEVER)
            assertTrue(spoken.any { "protocol ${session.version.protocolId}" in it }, spoken.toString())
            spoken.clear()
            chord(KeyCodes.KEY_J)
            assertEquals(debug[visibility], if (overlay) DebugEntryStatus.IN_OVERLAY else DebugEntryStatus.ALWAYS_ON)
            assertTrue(spoken.none { "protocol ${session.version.protocolId}" in it }, spoken.toString())

            chord(KeyCodes.KEY_W)
            assertEquals(if (oldPolygon == PolygonModes.LINE) PolygonModes.FILL else PolygonModes.LINE, context.framebuffer.world.polygonMode)
            chord(KeyCodes.KEY_W)
            assertEquals(context.framebuffer.world.polygonMode, oldPolygon)
            context.framebuffer.world.polygonMode = PolygonModes.FILL
            for ((code, modifier, mode) in listOf(
                Triple(KeyCodes.KEY_W, KeyCodes.KEY_F3, PolygonModes.LINE),
                Triple(KeyCodes.KEY_P, KeyCodes.KEY_F4, PolygonModes.FILL),
                Triple(KeyCodes.KEY_P, KeyCodes.KEY_F4, PolygonModes.LINE),
                Triple(KeyCodes.KEY_W, KeyCodes.KEY_F3, PolygonModes.FILL),
            )) {
                chord(code, modifier = modifier)
                assertEquals(context.framebuffer.world.polygonMode, mode)
            }

            for ((code, entry) in entries) {
                debug[entry] = DebugEntryStatus.NEVER
                chord(code)
                assertEquals(debug[entry], if (overlay) DebugEntryStatus.IN_OVERLAY else DebugEntryStatus.ALWAYS_ON)
            }

            bindings[debugModifier] = KeyBinding(KeyActions.CHANGE to emptySet())
            bindings[debugModifier] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F7))
            debug[visibility] = DebugEntryStatus.NEVER
            spoken.clear()
            chord(KeyCodes.KEY_J, modifier = KeyCodes.KEY_F7)
            assertEquals(debug[visibility], if (overlay) DebugEntryStatus.IN_OVERLAY else DebugEntryStatus.ALWAYS_ON)
            assertTrue(spoken.none { "protocol ${session.version.protocolId}" in it }, spoken.toString())
        } finally {
            if (oldModifier == null) bindings.remove(debugModifier) else bindings[debugModifier] = oldModifier
            debug.read(debugProfile)
            debug.save()
            rendering.fog.enabled = oldFog
            rendering.performance.smartCulling = oldCulling
            context.framebuffer.world.polygonMode = oldPolygon
            context.debugShortcuts?.cancelProfiling()
            session.profiles.gui.chat.narrator = narratorMode
            session.chat.narrator.speaker = speaker
            debug.overlayVisible = overlay
        }
    })

    fun `F3 and 5 selects the environment attribute and returns to the parent screen`() = assertTrue(RenderTestUtil.rendering.runOnRenderThread {
        val context = RenderTestUtil.context
        val renderer = context.renderer[GUIRenderer]!!
        val visualizer = context.renderer[WorldDebugRenderer]!!
        val gui = renderer.gui
        val debug = context.debug
        val hud = context.environment.profiles.gui.hud
        val reduced = hud.reducedDebugInfo
        val overlay = debug.overlayVisible
        val debugProfile = debug.json()
        val attribute = debug.selectedEnvironmentAttribute
        val parent = DebugOptionsScreen(renderer)
        gui.push(parent)
        try {
            hud.reducedDebugInfo = true
            f3(KeyCodes.KEY_5)
            assertSame(gui.screens.first(), parent)
            assertEquals(debug.overlayVisible, overlay)

            hud.reducedDebugInfo = false
            debug.selectedEnvironmentAttribute = EnvironmentAttributes.FOG_COLOR
            debug[DebugEntries.VISUALIZE_ENVIRONMENT_ATTRIBUTE] = DebugEntryStatus.ALWAYS_ON
            visualizer.prepareDrawAsync()
            visualizer.postPrepareDraw()
            val fogColorMesh = visualizer.mesh
            assertNotNull(fogColorMesh)
            f3(KeyCodes.KEY_5)
            val options = gui.screens.first() as EnvironmentAttributeOptionsScreen
            assertSame(gui.screens[1], parent)
            assertEquals(debug.overlayVisible, overlay)
            options.focus(options.list)
            context.input.simulate(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            context.input.simulate(KeyCodes.KEY_DOWN, KeyChangeTypes.RELEASE)
            assertSame(debug.selectedEnvironmentAttribute, EnvironmentAttributes.FOG_END)
            visualizer.prepareDrawAsync()
            visualizer.postPrepareDraw()
            assertNotNull(visualizer.mesh)
            assertNotSame(visualizer.mesh, fogColorMesh)

            f3(KeyCodes.KEY_5)
            assertSame(gui.screens.first(), parent)
            assertEquals(debug.overlayVisible, overlay)
        } finally {
            if (gui.screens.firstOrNull() is EnvironmentAttributeOptionsScreen) gui.pop()
            if (gui.screens.firstOrNull() === parent) gui.pop()
            hud.reducedDebugInfo = reduced
            debug.overlayVisible = overlay
            debug.read(debugProfile)
            debug.save()
            debug.selectedEnvironmentAttribute = attribute
        }
    })

    /**
     * Runs [test] with permission 2, full debug info and [target] under the crosshair, recording the clipboard.
     * It runs on the render thread, like the key events of the window: every frame looks for the target again, so a frame in between would replace [target].
     */
    private fun inspect(target: Any, test: (TestNetwork, MutableList<String>) -> Unit) = assertTrue(RenderTestUtil.rendering.runOnRenderThread {
        val context = RenderTestUtil.context
        val session = context.session!!
        val network = session.connection as TestNetwork
        val permission = session.player.permissionLevel
        val previous = session.camera.target.target
        val reduced = context.environment.profiles.gui.hud.reducedDebugInfo
        val api = SystemUtil.api
        val clipboard = mutableListOf<String>()
        SystemUtil.api = object : SystemAPI {
            override fun openURL(url: String) = Unit
            override fun openFile(file: File) = Unit
            override fun getClipboard(): String? = clipboard.lastOrNull()
            override fun setClipboard(data: String) {
                clipboard += data
            }
        }
        try {
            context.environment.profiles.gui.hud.reducedDebugInfo = false
            session.player.permissionLevel = 2
            session.camera.target::target.forceSet(DataObserver(target))
            while (network.take() != null) Unit
            test(network, clipboard)
        } finally {
            SystemUtil.api = api
            session.player.permissionLevel = permission
            session.camera.target::target.forceSet(DataObserver(previous))
            context.environment.profiles.gui.hud.reducedDebugInfo = reduced
        }
    })

    private fun f3(code: KeyCodes) {
        val input = RenderTestUtil.context.input
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(code, KeyChangeTypes.PRESS)
        input.simulate(code, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
    }

    private fun stone() = RenderTestUtil.context.session!!.let { BlockTarget(Vec3d(1.5, 2.5, 3.5), 1.0, Directions.UP, it.registries.block[minecraft("stone")]!!.states.default, null, BlockPosition(1, 2, 3)) }

    fun `F3 and I without Shift queries the server also for a block without block entity`() = inspect(stone()) { network, clipboard ->
        val session = RenderTestUtil.context.session!!
        f3(KeyCodes.KEY_I)
        val query = generateSequence { network.take() }.filterIsInstance<BlockNbtC2SP>().toList().single()
        assertEquals(query.blockPosition, BlockPosition(1, 2, 3))
        assertTrue(clipboard.isEmpty())
        session.debugSubscriber.completeTagQuery(query.transactionId, null)
        assertEquals(clipboard, listOf("/setblock 1 2 3 minecraft:stone"))

        f3(KeyCodes.KEY_I)
        val typed = generateSequence { network.take() }.filterIsInstance<BlockNbtC2SP>().toList().single()
        session.debugSubscriber.completeTagQuery(typed.transactionId, mapOf("Lock" to "k", "Count" to 1.toByte(), "Time" to 5L, "Items" to listOf(mapOf("Slot" to 0.toByte()))))
        assertEquals(clipboard.last(), "/setblock 1 2 3 minecraft:stone{Count:1b,Items:[{Slot:0b}],Lock:\"k\",Time:5L}")
    }

    fun `the server's answer to F3 and I reaches the clipboard on the render thread`() = inspect(stone()) { network, clipboard ->
        val context = RenderTestUtil.context
        f3(KeyCodes.KEY_I)
        val query = generateSequence { network.take() }.filterIsInstance<BlockNbtC2SP>().toList().single()
        thread { context.session!!.debugSubscriber.completeTagQuery(query.transactionId, null) }.join()
        assertTrue(clipboard.isEmpty())
        context.queue.work()
        assertEquals(clipboard, listOf("/setblock 1 2 3 minecraft:stone"))
    }

    fun `F3 and I copies the server entity data as typed tag text without UUID and Pos`() {
        val session = RenderTestUtil.context.session!!
        val entity = session.player
        val id = entity.id!!
        inspect(EntityTarget(Vec3d(0.5, 1.0, 0.5), 1.0, Directions.UP, entity)) { network, clipboard ->
            f3(KeyCodes.KEY_I)
            val query = generateSequence { network.take() }.filterIsInstance<EntityNbtC2SP>().toList().single()
            assertEquals(query.entityId, id)
            session.debugSubscriber.completeTagQuery(query.transactionId, mapOf("UUID" to intArrayOf(1, 2, 3, 4), "Pos" to listOf(1.0, 2.0, 3.0), "Air" to 300.toShort(), "Health" to 20.0f))
            val position = entity.physics.position
            assertEquals(clipboard.single(), DebugFormat.summonCommand(entity.type.identifier.toString(), position.x, position.y, position.z) + " {Air: 300s, Health: 20.0f}")
        }
    }

    /** Runs [test] on the render thread with [screen] taking the keys as the open screen, restoring the overlay state the F3 releases may flip. */
    private fun withScreen(screen: InputHandler, test: () -> Unit) {
        val context = RenderTestUtil.context
        assertTrue(context.rendering.runOnRenderThread {
            val handler = context.input.handler.handler
            val overlay = context.debug.overlayVisible
            context.input.handler.handler = screen
            try {
                test()
            } finally {
                context.input.handler.handler = handler
                context.debug.overlayVisible = overlay
            }
        })
    }

    fun `an F6 the open screen captures does not open the debug options`() {
        val gui = RenderTestUtil.context.renderer[GUIRenderer]!!.gui
        var capture = true
        val screen = object : InputHandler {
            override fun onKey(code: KeyCodes, change: KeyChangeTypes) = capture && code == KeyCodes.KEY_F6
        }
        withScreen(screen) {
            f3(KeyCodes.KEY_F6)
            assertTrue(gui.screens.none { it is DebugOptionsScreen }, gui.screens.toString())
            capture = false
            f3(KeyCodes.KEY_F6)
            val opened = gui.screens.any { it is DebugOptionsScreen }
            if (opened) gui.clear()
            assertTrue(opened, gui.screens.toString())
        }
    }

    fun `a rebound advanced tooltips chord acts on its new key with feedback while a screen is open`() {
        val context = RenderTestUtil.context
        val session = context.session!!
        val name = libreblock("debug_advanced_tooltips")
        val bindings = context.environment.profiles.controls.bindings
        val saved = bindings[name]
        val tooltips = ContainerGUIManager.advancedTooltips
        val mode = session.profiles.gui.chat.narrator
        val speaker = session.chat.narrator.speaker
        val spoken = mutableListOf<String>()
        session.profiles.gui.chat.narrator = NarratorModes.SYSTEM
        session.chat.narrator.speaker = ChatNarrator.Speaker { text, _, _ -> spoken += text }
        try {
            bindings[name] = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_J))
            withScreen(object : InputHandler {}) {
                f3(KeyCodes.KEY_H)
                assertEquals(ContainerGUIManager.advancedTooltips, tooltips)
                f3(KeyCodes.KEY_J)
            }
            assertEquals(ContainerGUIManager.advancedTooltips, !tooltips)
            val key = if (tooltips) "debug.advanced_tooltips.off" else "debug.advanced_tooltips.on"
            val feedback = session.language.forceTranslate(minecraft(key)).message
            assertTrue(spoken.any { feedback in it }, spoken.toString())
        } finally {
            if (saved == null) bindings.remove(name) else bindings[name] = saved
            ContainerGUIManager.advancedTooltips = tooltips
            session.profiles.gui.chat.narrator = mode
            session.chat.narrator.speaker = speaker
        }
    }

    fun `the reload overlay lets keys reach the screen but not the pointer, mouse buttons or typed text`() {
        val context = RenderTestUtil.context
        val renderer = context.renderer[GUIRenderer]!!
        val keys = mutableListOf<Pair<KeyCodes, KeyChangeTypes>>()
        var toggled = false
        assertTrue(context.rendering.runOnRenderThread {
            val overlay = renderer.overlay
            val visible = context.debug.overlayVisible
            renderer.overlay = ReloadOverlay::class.java.allocate()
            try {
                // without a screen nothing takes the key
                assertFalse(renderer.onKey(KeyCodes.KEY_H, KeyChangeTypes.PRESS))
                assertTrue(renderer.onKey(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE))
                assertTrue(renderer.onCharPress('a'.code))
                assertTrue(renderer.onMouseMove(Vec2f(1.0f, 1.0f)))
                context.input.handler.handler = object : InputHandler {
                    override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
                        keys += code to change
                        return renderer.onKey(code, change)
                    }
                }
                context.input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
                context.input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
                toggled = context.debug.overlayVisible != visible
            } finally {
                renderer.overlay = overlay
                context.input.handler.handler = null
                context.debug.overlayVisible = visible
            }
        })
        assertEquals(keys, listOf(KeyCodes.KEY_F3 to KeyChangeTypes.PRESS, KeyCodes.KEY_F3 to KeyChangeTypes.RELEASE))
        assertTrue(toggled, "the screen did not take the F3 release, so the overlay toggles")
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

    /** Starts a capture with the supplied CPU tick [readings], then runs one frame per wall clock time in [walls]. */
    private fun profile(readings: List<Array<LongArray>>, walls: List<Long>): Profiled {
        val rendering = RenderTestUtil.rendering
        val context = RenderTestUtil.context
        val queue = ArrayDeque(readings)
        var reads = 0
        var wall = walls.first()
        val shortcuts = DebugShortcuts(context, cpuTicks = { reads++; queue.removeFirst() }, wall = { wall })
        val world = context.session!!.world
        var result: Profiled? = null
        assertTrue(rendering.runOnRenderThread {
            val previous = context.debugShortcuts
            val loaded = world.loaded
            try {
                world.loaded = true
                context.debugShortcuts = shortcuts
                assertEquals(reads, 0)
                shortcuts.toggleProfiling()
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
                shortcuts.cancelProfiling()
                context.debugShortcuts = previous
                world.loaded = loaded
            }
        })
        return result!!
    }

    /** The tick readings, per CPU: 10 % busy since boot at the capture start, then 25 % busy from the capture start to frame 1, then 50 % busy (IO wait counting as idle) up to the re-read. */
    fun `profiling reads CPU load on the first frame and samples during render extraction`() {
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
     * Frame 1 reads the same ticks as the capture start: no CPU is measured, so none is sampled, and frame 2 does not read again within 501 ms.
     * The re-read at frame 3 measures from the start (25 %); the one at frame 4 sees no advance and keeps 25 %; frame 5 measures from frame 3 (75 %).
     * The rows start at the first sampled frame.
     */
    fun `a cpu read without advanced ticks keeps the previous load and an unmeasured cpu is not sampled`() {
        val start = cpuTicks(100, 900)
        val second = cpuTicks(125, 975)
        val profiled = profile(listOf(start, start, second, second, cpuTicks(200, 1000)), listOf(1_000_000L, 1_000_001L, 1_000_503L, 1_001_005L, 1_001_507L))
        assertEquals(profiled.reads, 5, "the baseline, frame 1, then the re-reads at frames 3, 4 and 5")
        assertEquals(profiled.cpu.drop(1), listOf(cpuRow(3, "25.0"), cpuRow(4, "25.0"), cpuRow(5, "75.0"), ""))
    }

    /**
     * CPU 0 advances by frame 1, the others not before the re-read at frame 2: frame 1 samples CPU 0 only, the others have no sample there (written 0.0).
     * At frame 2 CPU 0 keeps its 25 % and the others measure 25 % from the start; frame 3 measures 75 % for all.
     * The CPUs that are never measured in a capture keep their columns, and the rows still only cover the sampled frames.
     */
    fun `cpus measured and unmeasured at the same read`() {
        val cpus = Runtime.getRuntime().availableProcessors()
        if (cpus < 2) throw SkipException("needs two CPUs")
        val start = cpuTicks(100, 900)
        val first = Array(cpus) { if (it == 0) longArrayOf(125L, 0L, 0L, 975L, 0L, 0L, 0L, 0L) else start[it] }
        val profiled = profile(listOf(start, first, cpuTicks(125, 975), cpuTicks(200, 1000)), listOf(1_000_000L, 1_000_503L, 1_001_005L))
        assertEquals(profiled.reads, 4, "the baseline, frame 1 and the re-reads at frames 2 and 3")
        assertEquals(profiled.cpu.first().split(',').toSet(), setOf("@tick") + (0 until cpus).map { "cpu#$it" })
        val one = (listOf("1", "25.0") + List(cpus - 1) { "0.0" }).joinToString(",")
        assertEquals(profiled.cpu.drop(1), listOf(one, cpuRow(2, "25.0"), cpuRow(3, "75.0"), ""))

        val never = Array(cpus) { if (it == 0) longArrayOf(125L, 0L, 0L, 975L, 0L, 0L, 0L, 0L) else start[it] }
        val idle = profile(listOf(start, never, never), listOf(1_000_000L, 1_000_503L))
        assertEquals(idle.cpu.first().split(',').toSet(), setOf("@tick") + (0 until cpus).map { "cpu#$it" })
        assertEquals(idle.cpu.drop(1), listOf(one, (listOf("2", "25.0") + List(cpus - 1) { "0.0" }).joinToString(","), ""))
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
            var failed = 0
            for (failing in 1..total) {
                val error = IllegalStateException("broken step $failing")
                var steps = 0
                val thrown = runCatching { rendering.attachSession(session) { if (++steps == failing) throw error; false } }.exceptionOrNull()
                if (steps < failing) { // steps that fit into one frame run together, so a faster attach has fewer of them
                    assertNull(thrown)
                    rendering.detachSession()
                    continue
                }
                failed++
                assertSame(thrown, error, "step $failing of $total: ${thrown?.stackTraceToString()}")
                assertEquals(error.suppressed.map { it.toString() }, emptyList<String>(), "step $failing of $total")
                assertNull(context.session)
                assertNull(context.preparing)
                assertNull(context.cameraOrNull)
                assertNull(context.skeletalOrNull)
                session.world.environment.camera()
                assertTrue(rendering.runOnRenderThread {}, "the render loop stopped")
            }
            assertTrue(failed > 2)
        } finally {
            if (context.session == null) rendering.attachSession(session)
        }
        assertSame(context.session, session)
    }
}
