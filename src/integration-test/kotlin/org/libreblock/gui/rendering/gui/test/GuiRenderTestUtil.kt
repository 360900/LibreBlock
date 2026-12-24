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

package org.libreblock.gui.rendering.gui.test

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.camera.CameraTicker
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.widgets.WidgetInputTracker
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.reload.ResourceReloadManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals

object GuiRenderTestUtil {

    private fun createContext(): RenderContext {
        val context = RenderContext::class.java.allocate()
        context::rendering.forceSet(Rendering::class.java.allocate())
        context.font = FontManager(DummyFontType)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::realtime.forceSet(TickTimer())
        context::cameraTicker.forceSet(CameraTicker())
        context::queue.forceSet(Queue())
        context::window.forceSet(DummyWindow(context))

        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))

        return context
    }

    fun create(size: Vec2f = Vec2f(1920.0f, 1080.0f)): GUIRenderer {
        val renderer = GUIRenderer::class.java.allocate()
        renderer::scaledSize.forceSet(DataObserver(size))
        renderer::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
        renderer::halfSize.forceSet((size / 2.0f)._0)
        renderer::guiScale.forceSet(1)

        renderer::context.forceSet(createContext())
        renderer::atlas.forceSet(AtlasManager(renderer.context))
        renderer::widgetInput.forceSet(WidgetInputTracker())
        renderer::gui.forceSet(GUIManager(renderer))
        renderer::preedit.forceSet(PreeditLayer(renderer))
        renderer::nowPlaying.forceSet(ToastSpec.NowPlaying.Panel())

        return renderer
    }

    /** A renderer for container and recipe-book screens with the session wiring those screens read. */
    fun create(session: PlaySession, size: Vec2f = Vec2f(427.0f, 240.0f)): GUIRenderer {
        val gui = create(size)
        GUIRenderer::class.java.getDeclaredField("profile").apply { isAccessible = true }.set(gui, session.profiles.gui)
        gui.context.session = session
        gui.context::events.forceSet(EventMaster())
        gui.context::reloadManager.forceSet(ResourceReloadManager())
        val renderers = RendererManager::class.java.allocate()
        RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(renderers, linkedMapOf<Any, Any>())
        gui.context::renderer.forceSet(renderers)
        val input = InputManager(gui.context)
        gui.context::input.forceSet(input)
        input.init()
        gui.context::models.forceSet(ModelLoader(gui.context))
        gui.context::tints.forceSet(TintManager(gui.context))
        return gui
    }


    /** A font whose glyphs all advance [advance] pixels and draw 5 by 8, for layout tests. */
    fun font(advance: Float = 5.0f): FontManager {
        val texture = DummyTexture()
        val glyph = object : CodePointRenderer {
            override val advance = advance
            override val quadWidth = 5.0f
            override val quadHeight = 8.0f
            override val topOffset = 0.0f

            override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
                consumer.addChar(position, Vec2f(position.x + quadWidth, position.y + quadHeight), texture, Vec2f.EMPTY, Vec2f.ONE, 0.0f, 0.0f, color, options)
            }
        }
        return FontManager(object : FontType {
            override fun get(codePoint: Int) = glyph
        })
    }

    fun Element.assetSize(size: Vec2f) {
        assertEquals(this.size, size)
    }

    fun Element.assetPrefSize(size: Vec2f) {
        assertEquals(this.prefSize, size)
    }
}
