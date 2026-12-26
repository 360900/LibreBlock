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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.UnsafeVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureManager
import java.lang.reflect.Proxy
import kotlin.test.assertEquals

class WorldScreenTitleTest {

    private class Probe(guiRenderer: GUIRenderer) : WorldScreen(guiRenderer) {
        override fun layout(width: Int, height: Int) = Unit

        fun drawTitle(canvas: HudCanvas, title: ChatComponent) = centred(canvas, title, 50)
    }

    private fun field(target: Any, name: String): java.lang.reflect.Field {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            try {
                return type.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        error("No field $name on ${target.javaClass.name}")
    }

    private fun <T> set(target: Any, name: String, value: T) = field(target, name).set(target, value)

    @Test
    fun `a title wider than the screen stays on one centred line`() {
        val drawn = ArrayList<Vec2f>()
        val glyph = object : CodePointRenderer {
            override val advance = 5.0f

            override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
                drawn += Vec2f(position.x, position.y)
            }
        }
        val font = object : FontType {
            override fun get(codePoint: Int): CodePointRenderer = glyph
        }
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        set(context, "font", FontManager(font))
        set(context, "fontRevision", 0)
        val white = UnsafeUtil.UNSAFE.allocateInstance(Texture::class.java) as Texture
        val textures = UnsafeUtil.UNSAFE.allocateInstance(OpenGlTextureManager::class.java) as TextureManager
        set(textures, "whiteTexture", CodeTexturePart(white, size = Vec2i(16, 16)))
        set(context, "textures", textures)
        val gui = UnsafeUtil.UNSAFE.allocateInstance(GUIRenderer::class.java) as GUIRenderer
        set(gui, "context", context)
        set(gui, "scaledSize\$delegate", Vec2f(427.0f, 240.0f).observed())
        set(gui, "halfSize", UnsafeVec2f(213.5f, 120.0f))
        val probe = Probe(gui)
        val consumer = Proxy.newProxyInstance(GuiVertexConsumer::class.java.classLoader, arrayOf(GuiVertexConsumer::class.java)) { _, _, _ -> null } as GuiVertexConsumer
        val canvas = HudCanvas(gui, Vec2f.EMPTY, consumer, null)

        probe.drawTitle(canvas, TextComponent("a".repeat(100)))

        assertEquals(100, drawn.size)
        assertEquals(setOf(50.0f), drawn.map { it.y }.toSet())
        assertEquals(-37.0f, drawn.first().x)
    }
}
