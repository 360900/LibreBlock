/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class ClientLifecycleTest {

    fun `attach detach and attach again`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false)
            assertEquals(client.state, ClientStates.TITLE)

            val context = client.context
            val window = context.window
            val loop = client.loop
            assertTrue(context.window is DummyWindow)
            assertTrue(context.system is DummyRenderSystem)
            assertNull(context.session)

            val guiRenderer = context.renderer[GUIRenderer]
            assertNotNull(guiRenderer)
            assertNull(guiRenderer?.hud)
            assertTrue((guiRenderer?.gui?.elementOrder?.singleOrNull() as? LayoutedGUIElement<*>)?.layout is TitleScreen)

            awaitFrames(context, 2)
            assertSamplers(context)
            val base = Snapshot.of(context)
            val session = createPlaySession()
            var expected = base

            repeat(3) { cycle ->
                client.enterPlay(session)
                assertEquals(client.state, ClientStates.PLAYING)
                assertEquals(context.session, session)
                assertNotNull(guiRenderer?.hud)
                assertTrue(guiRenderer?.gui?.elementOrder?.isEmpty() == true)
                assertTrue(context.renderer.count() > base.renderers)
                assertTrue(context.framebuffer.count() > base.framebuffers)
                assertTrue(context.textures.static.textureCount() > base.textures)
                assertTrue(context.textures.static.arrayCount() > base.textureArrays)
                assertTrue(context.environment.events.size > base.listeners)
                assertTrue(context.input.bindings.count() > base.bindings)
                assertTrue(context.system.shader.count() > base.shaders)
                awaitFrames(context, 2)
                assertSamplers(context)

                client.leavePlay()
                assertEquals(client.state, ClientStates.TITLE)
                assertNull(context.session)
                assertNull(guiRenderer?.hud)
                assertTrue((guiRenderer?.gui?.elementOrder?.singleOrNull() as? LayoutedGUIElement<*>)?.layout is TitleScreen)
                awaitFrames(context, 2)
                assertSamplers(context)
                val current = Snapshot.of(context)
                if (cycle == 0) {
                    assertEquals(current.copy(shaders = base.shaders), base)
                    expected = current
                } else {
                    assertEquals(current, expected)
                }
                assertTrue(context.window === window)
                assertTrue(client.loop === loop)
            }
        } finally {
            client.stop()
        }
    }

    private fun assertSamplers(context: RenderContext) {
        val array = context.textures.static as DummyStaticTextureArray
        val indices = array.textureIndices
        for (shader in context.system.shader) {
            if (shader !is TextureShader) continue
            val native = shader.native
            assertTrue(native is DummyNativeShader)
            val samplers = (native as DummyNativeShader).samplers

            for (index in indices) {
                assertEquals(samplers["uTextures[$index]"], index, "Missing sampler for texture unit $index on $shader")
            }
            for ((name, unit) in samplers) {
                val index = name.removePrefix("uTextures[").removeSuffix("]").toIntOrNull() ?: continue
                if (index in indices) continue
                assertEquals(unit, 0, "Stale sampler $name points at texture unit $unit on $shader")
            }
        }
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        return session
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private data class Snapshot(
        val renderers: Int,
        val listeners: Int,
        val bindings: Int,
        val shaders: Int,
        val framebuffers: Int,
        val textures: Int,
        val textureArrays: Int,
    ) {
        companion object {
            fun of(context: RenderContext) = Snapshot(
                renderers = context.renderer.count(),
                listeners = context.environment.events.size,
                bindings = context.input.bindings.count(),
                shaders = context.system.shader.count(),
                framebuffers = context.framebuffer.count(),
                textures = context.textures.static.textureCount(),
                textureArrays = context.textures.static.arrayCount(),
            )
        }
    }
}
