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

import org.libreblock.data.tutorial.Tutorial
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugShortcuts
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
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
                    world.mesh.buffer -> draws += "world"
                    buffers.gui.mesh.buffer -> draws += "gui"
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

        rendering.detachSession()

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
    }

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
