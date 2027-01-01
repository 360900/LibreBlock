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

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.SpyglassOverlay
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.shader.ShaderManager
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class SpyglassOverlayTest {
    private val uploads = ArrayList<DummyVertexBuffer>()
    private var draws = 0

    private fun gui(): GUIRenderer {
        val gui = GuiRenderTestUtil.create(SessionTestUtil.createSession(), Vec2f(960.0f, 540.0f))
        val context = gui.context
        context::thread.forceSet(Thread.currentThread())
        context::shaders.forceSet(ShaderManager(context))
        RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(context.renderer, linkedMapOf<Any, Any>(GUIRenderer to gui))
        val system = context.system as DummyRenderSystem
        system.onUpload = { uploads += it }
        system.onDraw = { draws++ }
        return gui
    }

    fun `the scope is uploaded only when its square changes`() {
        val gui = gui()
        val overlay = SpyglassOverlay(gui.context)
        val texture = SpyglassOverlay::class.java.getDeclaredField("texture").apply { isAccessible = true }.get(overlay) as Texture
        texture.renderData = DummyTextureRenderData
        texture.state = TextureStates.LOADED
        repeat(3) { overlay.draw() }
        assertEquals(uploads.size, 2) // scope and border
        assertEquals(draws, 6)
        val scope = uploads.first().data.toList().chunked(uploads.first().struct.floats)
        assertEquals(scope.map { it[0] }.toSet(), setOf(345 * 2.0f / 960 - 1.0f, 615 * 2.0f / 960 - 1.0f))
        assertEquals(scope.map { it[1] }.toSet(), setOf(1.0f - 135 * 2.0f / 540, 1.0f - 405 * 2.0f / 540))

        gui::scaledSize.forceSet(DataObserver(Vec2f(480.0f, 270.0f)))
        repeat(3) { overlay.draw() }
        assertEquals(uploads.size, 4)

        gui.context.textures.static.redraw()
        repeat(3) { overlay.draw() }
        assertEquals(uploads.size, 6)

        overlay.unload()
        repeat(3) { overlay.draw() }
        assertEquals(uploads.size, 8)
        assertEquals(draws, 24)
    }
}
