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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.abs

/** No element keeps glyphs or text sizes from before a font rebuild, whether or not it was drawn in the frame of the rebuild (rendering/text statements 1 to 3, data/translations-fonts statement 24). */
@Test(groups = ["font", "gui"])
class FontRevisionTest {

    /** Fonts whose every glyph samples the texture at [u] and advances by [advance] */
    private fun fonts(u: Float, advance: Float) = FontManager(object : FontType {
        private val glyph = DummyCodePointRenderer(uvStart = Vec2f(u, 0.0f), uvEnd = Vec2f(u + 0.01f, 0.1f), advance = advance)
        override fun get(codePoint: Int) = glyph
    })

    private fun gui() = GuiRenderTestUtil.create().apply { context.font = fonts(OLD, 5.0f) }

    /** What FontManager.reload leaves behind: new fonts and a new font revision, then frames in which the element is not drawn */
    private fun reload(gui: GUIRenderer) {
        gui.context.font = fonts(NEW, 7.0f)
        gui.context.fontRevision++
        gui.resolutionUpdate = true
        gui.resolutionUpdate = false
    }

    /** One frame: the texture u of every vertex [draw] emits */
    private fun frame(gui: GUIRenderer, draw: (GuiMeshCache) -> Unit): List<Float> {
        val target = GuiMeshCache(gui.context, gui.halfSize)
        draw(target)
        val data = target.data.toArray()
        return (data.indices step GuiMeshBuilder.GUIMeshStruct.floats).map { data[it + 2] }
    }

    private fun frame(gui: GUIRenderer, element: Element) = frame(gui) { element.render(Vec2f(10, 10), it, null) }

    private fun List<Float>.has(u: Float) = any { abs(it - u) < 0.02f }

    fun `a cached text element draws the glyphs of the rebuilt fonts`() {
        val gui = gui()
        val text = TextElement(gui, "ab", background = null)
        val width = text.size.x
        assertTrue(frame(gui, text).has(OLD))
        assertTrue(text.cacheUpToDate)

        reload(gui)
        val drawn = frame(gui, text)
        assertTrue(drawn.has(NEW), "no glyph of the rebuilt fonts: $drawn")
        assertFalse(drawn.has(OLD), "glyphs of the old fonts: $drawn")
        assertEquals(text.size.x, width + 2 * 2.0f)
        assertEquals(text.prefSize.x, width + 2 * 2.0f)
    }

    fun `a text size read before the next draw is laid out with the rebuilt fonts`() {
        val gui = gui()
        val text = TextElement(gui, "ab", background = null)
        val width = text.size.x
        reload(gui)
        assertEquals(text.size.x, width + 2 * 2.0f)
        assertEquals(text.info.lines.single().width, text.size.x)
    }

    fun `a button keeps no glyph of its label`() {
        val gui = gui()
        val button = ButtonElement(gui, "ab") {}.apply { size = Vec2f(60, 20) }
        assertTrue(frame(gui, button).has(OLD))
        reload(gui)
        val drawn = frame(gui, button)
        assertTrue(drawn.has(NEW), "no glyph of the rebuilt fonts: $drawn")
        assertFalse(drawn.has(OLD), "glyphs of the old fonts: $drawn")
    }

    fun `a label drawn through a canvas, as the title screen version line, is rebuilt`() {
        val gui = gui()
        val label = TextElement(gui, "ab", background = null)
        fun draw() = frame(gui) { HudCanvas(gui, Vec2f.EMPTY, it, null, width = 400, height = 300).element(label, 2.0f, 280.0f) }
        assertTrue(draw().has(OLD))
        reload(gui)
        val drawn = draw()
        assertTrue(drawn.has(NEW))
        assertFalse(drawn.has(OLD), "glyphs of the old fonts: $drawn")
    }

    fun `an unchanged font revision keeps the cache`() {
        val gui = gui()
        val text = TextElement(gui, "ab", background = null)
        frame(gui, text)
        val revision = text.cache.revision
        frame(gui, text)
        assertEquals(text.cache.revision, revision)
    }

    private companion object {
        const val OLD = 0.3f
        const val NEW = 0.7f
    }
}
