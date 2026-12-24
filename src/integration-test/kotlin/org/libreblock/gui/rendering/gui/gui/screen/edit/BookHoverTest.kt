/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The hover text of a book page follows the page below a resting pointer. */
@Test(groups = ["gui"])
class BookHoverTest {
    private val pointer = Vec2f(EditScreenSpec.pageTextX(400) + 3.0f, EditScreenSpec.PAGE_TEXT_Y + 3.0f)

    private fun renderer() = GuiRenderTestUtil.create(SessionTestUtil.createSession(), Vec2f(400.0f, 300.0f)).apply { this::popper.forceSet(PopperManager(this)) }

    private fun page(hover: String?) = TextComponent("page text").apply { hover?.let { hoverEvent = TextHoverEvent(TextComponent(it)) } }

    private fun open(renderer: GUIRenderer, vararg pages: ChatComponent): BookViewScreen {
        val screen = BookViewScreen(renderer, pages.toList(), sound = false)
        renderer.gui.push(screen)
        renderer::currentMousePosition.forceSet(DataObserver(pointer))
        renderer.hover()
        return screen
    }

    private fun TextPopper.textElement() = TextPopper::class.java.getDeclaredField("textElement").apply { isAccessible = true }.get(this) as TextElement

    private fun GUIRenderer.hoverTexts() = popper.shown.filterIsInstance<TextPopper>().filter { !it.dead }.map { it.textElement().chatComponent.message }

    private fun BookViewScreen.press(key: KeyCodes) = onKey(key, KeyChangeTypes.PRESS)

    fun `turning to a plain page removes the hover text`() {
        val renderer = renderer()
        val screen = open(renderer, page("first"), page(null))
        assertEquals(renderer.hoverTexts(), listOf("first"))
        screen.press(KeyCodes.KEY_PAGE_DOWN)
        assertEquals(renderer.hoverTexts(), emptyList<String>())
        screen.press(KeyCodes.KEY_PAGE_UP)
        assertEquals(renderer.hoverTexts(), listOf("first"))
    }

    fun `turning to a page with another hover text shows it`() {
        val renderer = renderer()
        val screen = open(renderer, page("first"), page("second"))
        screen.press(KeyCodes.KEY_PAGE_DOWN)
        assertEquals(renderer.hoverTexts(), listOf("second"))
    }
}
