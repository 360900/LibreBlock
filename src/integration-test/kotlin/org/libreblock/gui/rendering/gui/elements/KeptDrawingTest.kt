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

package org.libreblock.gui.rendering.gui.elements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.TextCache
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.KeptContent
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class KeptDrawingTest {
    private class Counting(gui: GUIRenderer, val during: Counting.() -> Unit = {}) : Element(gui) {
        var draws = 0
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            draws++
            HudCanvas(guiRenderer, offset, consumer, options).fill(0, 0, 10, 10, -1)
            during()
        }

        override fun forceSilentApply() = Unit
        override fun onChildChange(child: Element) = Unit
    }

    private fun gui() = GuiRenderTestUtil.create(Vec2f(200.0f, 100.0f))

    private fun Counting.frame() = render(Vec2f.EMPTY, GuiMeshCache(context, guiRenderer.halfSize), null)

    fun `an unchanged element is drawn once`() {
        val element = Counting(gui())
        repeat(5) { element.frame() }
        assertEquals(element.draws, 1)
        element.cacheUpToDate = false
        repeat(5) { element.frame() }
        assertEquals(element.draws, 2)
    }

    fun `an animated element is drawn in every frame`() {
        val element = Counting(gui()) { GuiAnimation.mark() }
        repeat(5) { element.frame() }
        assertEquals(element.draws, 5)
    }

    /** A packet or tick that changes the element while the render thread draws it. */
    fun `a change from another thread during the drawing is drawn next`() {
        val element = Counting(gui()) { if (draws == 1) Thread { cacheUpToDate = false }.apply { start(); join() } }
        element.frame()
        assertFalse(element.cacheUpToDate)
        element.frame()
        element.frame()
        assertEquals(element.draws, 2)
    }

    private fun elsewhere(block: () -> Unit) = Thread(block).apply { start(); join() }

    /** Between the end of the drawing and the flag that says it is up to date. */
    fun `a change from another thread right after the drawing is drawn next`() {
        var draws = 0
        val element = object : Element(gui()) {
            override var cacheUpToDate: Boolean
                get() = super.cacheUpToDate
                set(value) {
                    if (value && draws == 1) elsewhere { super.cacheUpToDate = false }
                    super.cacheUpToDate = value
                }

            override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
                draws++
            }

            override fun forceSilentApply() = Unit
        }
        repeat(3) { element.render(Vec2f.EMPTY, GuiMeshCache(element.context, element.guiRenderer.halfSize), null) }
        assertEquals(draws, 2)
    }

    /** Once the drawing began to note what it depends on, before anything is drawn. */
    fun `a change from another thread right before the drawing is drawn next`() {
        var draws = 0
        var reads = 0
        val element = object : Element(gui()) {
            override val cache: GuiMeshCache
                get() {
                    if (++reads == START) elsewhere { cacheUpToDate = false }
                    return super.cache
                }

            override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
                draws++
            }

            override fun forceSilentApply() = Unit
        }
        fun frame() = element.render(Vec2f.EMPTY, GuiMeshCache(element.context, element.guiRenderer.halfSize), null)
        reads = 0
        repeat(3) { frame() }
        assertEquals(draws, 2)
    }

    private class Forgetful(gui: GUIRenderer) : Element(gui) {
        var color = -1
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = HudCanvas(guiRenderer, offset, consumer, options).fill(0, 0, 10, 10, color)
        override fun forceSilentApply() = Unit
    }

    private fun checked(block: () -> Unit): Long {
        val before = GuiCacheCheck.stale.get()
        val compared = GuiCacheCheck.compared.get()
        RenderingOptions.debugGuiCache = true
        try {
            block()
            Thread.sleep(GuiCacheCheck.GRACE / 1_000_000L + 20L)
            block()
        } finally {
            RenderingOptions.debugGuiCache = false
        }
        assertTrue(GuiCacheCheck.compared.get() > compared, "compared something")
        return GuiCacheCheck.stale.get() - before
    }

    fun `the cache check finds an element that forgets to say that it changed`() {
        val element = Forgetful(gui())
        val mesh = GUIMeshElement(element)
        mesh.prepareAsync()
        assertEquals(checked(mesh::prepareAsync), 0L)
        element.color = 0xFFFF0000.toInt()
        assertEquals(checked(mesh::prepareAsync), 1L)
        element.cacheUpToDate = false
        mesh.prepareAsync()
        assertEquals(checked(mesh::prepareAsync), 0L)
        mesh.unload()
    }

    fun `the cache check finds a stale child of an element that is drawn in every frame`() {
        val gui = gui()
        val child = Forgetful(gui)
        val outer = object : Element(gui) {
            override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
                GuiAnimation.mark()
                child.render(offset, consumer, options)
            }

            override fun forceSilentApply() = Unit
        }
        val mesh = GUIMeshElement(outer)
        mesh.prepareAsync()
        child.color = 0xFFFF0000.toInt()
        assertEquals(checked(mesh::prepareAsync), 1L)
        mesh.unload()
    }

    fun `the cache check finds stale kept content`() {
        val gui = gui()
        val content = KeptContent(gui)
        var color = -1
        fun frame(stale: Boolean) = content.draw(Vec2f.EMPTY, GuiMeshCache(gui.context, gui.halfSize), null, stale) { HudCanvas(gui, Vec2f.EMPTY, it, null).fill(0, 0, 10, 10, color) }
        frame(stale = true)
        assertEquals(checked { frame(stale = false) }, 0L)
        color = 0xFFFF0000.toInt()
        assertEquals(checked { frame(stale = false) }, 1L)
    }

    fun `a mesh is uploaded again only when its vertices changed`() {
        val element = Forgetful(gui())
        val mesh = GUIMeshElement(element)
        fun frame(): Mesh? {
            element.cacheUpToDate = false
            mesh.prepareAsync()
            return mesh.mesh
        }
        val first = frame()
        assertNotNull(first)
        assertSame(frame(), first)
        element.color = 0xFFFFFF55.toInt() // colours are bits in a float and compare as equal when they are no number
        val second = frame()
        assertNotSame(second, first)
        assertSame(frame(), second)
        element.color = 0
        assertNull(frame())
        element.color = 0xFFFFFF55.toInt()
        assertNotNull(frame())
        mesh.unload()
    }

    fun `kept content is drawn again when stale, moved or animated`() {
        val gui = gui()
        val content = KeptContent(gui)
        var draws = 0
        var animated = false
        fun frame(stale: Boolean = false, offset: Vec2f = Vec2f.EMPTY): Int {
            val target = GuiMeshCache(gui.context, gui.halfSize)
            content.draw(offset, target, null, stale) {
                draws++
                if (animated) GuiAnimation.mark()
                HudCanvas(gui, offset, it, null).fill(0, 0, 10, 10, -1)
            }
            return target.data.size
        }
        val size = frame(stale = true)
        assertEquals(frame(), size)
        assertEquals(draws, 1)
        frame(stale = true)
        assertEquals(draws, 2)
        frame(offset = Vec2f(1.0f, 0.0f))
        assertEquals(draws, 3)
        animated = true
        frame(stale = true)
        frame()
        frame()
        assertEquals(draws, 6)
    }

    private companion object {
        /** The read of the cache that the new drawing starts with, after those that found out that one is needed */
        const val START = 1
    }

    fun `texts are kept until they, their font or the size change`() {
        val gui = GuiRenderTestUtil.create(Vec2f(200.0f, 100.0f))
        gui.context.font = GuiRenderTestUtil.font()
        val texts = TextCache(gui)
        val properties = TextRenderProperties()
        fun element(text: String) = texts.use(TextComponent(text), properties, true, null) { it }
        val first = element("abc")
        assertEquals(element("abc") === first, true)
        assertEquals(element("abd") === first, false)
        assertEquals(texts.width(TextComponent("abc")), 15)
        gui.context.font = GuiRenderTestUtil.font(7.0f)
        gui.context.fontRevision++
        assertEquals(element("abc") === first, false)
        assertEquals(texts.width(TextComponent("abc")), 21)
    }
}
