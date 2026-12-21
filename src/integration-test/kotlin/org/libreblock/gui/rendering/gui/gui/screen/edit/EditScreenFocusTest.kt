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
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.gui.screen.spec.IconButtonElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Edit screen button highlight, arrow navigation and click focus. */
@Test(groups = ["gui"])
class EditScreenFocusTest {

    private fun renderer(): GUIRenderer {
        val session = SessionTestUtil.createSession()
        return GuiRenderTestUtil.create(session, Vec2f(400.0f, 300.0f)).apply {
            this::gui.forceSet(GUIManager(this))
            this::preedit.forceSet(PreeditLayer(this))
        }
    }

    private class ButtonScreen(renderer: GUIRenderer) : EditScreen(renderer) {
        val button = add(ButtonElement(guiRenderer, "Go") {}, Rect(10, 10, 150, 20))
        override fun layout(width: Int, height: Int, resize: Boolean) = Unit
    }

    private class NavigationScreen(renderer: GUIRenderer) : EditScreen(renderer) {
        val a = add(EditTextInput(guiRenderer, "", 32, TextRenderProperties(shadow = false)), Rect(10, 10, 100, 20))
        val b = add(ButtonElement(guiRenderer, "B") {}, Rect(10, 40, 100, 20))
        val c = add(ButtonElement(guiRenderer, "C") {}, Rect(120, 40, 100, 20))
        override fun layout(width: Int, height: Int, resize: Boolean) = Unit
    }

    private class RowScreen(renderer: GUIRenderer) : EditScreen(renderer) {
        val left = add(ButtonElement(guiRenderer, "Left") {}, Rect(0, 10, 100, 20))
        val box = add(EditTextInput(guiRenderer, "", 32, TextRenderProperties(shadow = false)), Rect(120, 10, 100, 20))
        val right = add(ButtonElement(guiRenderer, "Right") {}, Rect(240, 10, 100, 20))
        override fun layout(width: Int, height: Int, resize: Boolean) = Unit
    }

    private class ClickScreen(renderer: GUIRenderer) : EditScreen(renderer) {
        val box = add(EditTextInput(guiRenderer, "", 32, TextRenderProperties(shadow = false)), Rect(10, 10, 100, 20))
        val off = add(ButtonElement(guiRenderer, "Off", disabled = true) {}, Rect(10, 40, 100, 20))
        val on = add(ButtonElement(guiRenderer, "On") {}, Rect(120, 40, 100, 20))
        val slider = add(SliderElement(guiRenderer, "S", 0.0, 1.0, 0.5) {}, Rect(10, 70, 100, 20))
        override fun layout(width: Int, height: Int, resize: Boolean) = Unit
    }

    /** Keyboard focus shows the highlighted button sprite. */
    fun `a focused button draws the highlighted sprite`() {
        val renderer = renderer()
        ScreenSpriteTestUtil.loadButton(renderer.context.requireSession(), renderer)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val screen = ButtonScreen(renderer)
        screen.forceSilentApply()
        screen.focus(screen.button)
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "hovered")
        screen.focus(null)
        recording.clear()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "normal")
    }

    /** Arrow keys move focus by geometry as Tab does. */
    fun `arrow keys navigate between edit screen widgets`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        val screen = NavigationScreen(renderer)
        screen.forceSilentApply()
        screen.focus(screen.a)
        screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertSame(screen.focused, screen.b)
        screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertSame(screen.focused, screen.c)
        screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertSame(screen.focused, screen.a)
    }

    /** Left and Right in an editing single-line box stay in the box. */
    fun `an editing text box consumes left and right arrows`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val screen = RowScreen(renderer)
        screen.forceSilentApply()
        screen.focus(screen.box)
        screen.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertSame(screen.focused, screen.box)
        screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertSame(screen.focused, screen.box)
    }

    /** Only a handled left press focuses: an inactive button and other mouse buttons leave focus alone. */
    fun `inactive button and other mouse buttons do not take focus`() {
        val renderer = renderer()
        val screen = ClickScreen(renderer)
        screen.forceSilentApply()
        screen.focus(screen.box)
        screen.onMouseAction(Vec2f(20.0f, 45.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.box)
        screen.onMouseAction(Vec2f(130.0f, 45.0f), MouseButtons.RIGHT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.box)
        screen.onMouseAction(Vec2f(130.0f, 45.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.on)
    }

    /** A left press focuses edit boxes, active buttons and sliders. */
    fun `a handled left press focuses edit screen widgets`() {
        val renderer = renderer()
        val screen = ClickScreen(renderer)
        screen.forceSilentApply()
        screen.focus(screen.on)
        screen.onMouseAction(Vec2f(20.0f, 15.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.box)
        screen.onMouseAction(Vec2f(130.0f, 45.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.on)
        screen.onMouseAction(Vec2f(20.0f, 75.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.slider)
    }

    private fun tabThrough(screen: EditScreen, elements: List<Element>) {
        assertSame(screen.focused?.element, elements[0])
        for (index in 1 until elements.size) {
            screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            assertSame(screen.focused?.element, elements[index])
        }
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertSame(screen.focused?.element, elements[0])
    }

    /** The sign editor tabs through its four lines and Done in layout order. */
    fun `tab order on sign screen is unchanged`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        val state = session.registries.block[minecraft("oak_sign")]?.states?.default ?: TestBlocks.TestBlock(minecraft("oak_sign")).states.default
        val position = BlockPosition(0, 0, 0)
        val entity = SignBlockEntity(session, position, state)
        for ((index, line) in listOf("A", "B", "C", "D").withIndex()) entity[SignSides.FRONT].text[index] = TextComponent(line)
        val screen = SignEditScreen(renderer, position, SignSides.FRONT, entity)
        screen.forceSilentApply()
        val elements = screen.narratables().map { it.element as Element }
        assertEquals(elements.size, 5)
        assertEquals(elements.take(4).map { (it as EditTextInput).value }, listOf("A", "B", "C", "D"))
        assertTrue(elements[4] is ButtonElement)
        tabThrough(screen, elements)
    }

    /** The writable book editor tabs through its page, the visible page buttons, Sign and Done. */
    fun `tab order on book edit screen is unchanged`() {
        val renderer = renderer()
        val screen = BookEditScreen(renderer, Hands.MAIN, listOf("one", "two"))
        screen.forceSilentApply()
        val first = screen.narratables().map { it.element as Element }
        assertEquals(first.size, 4)
        assertEquals((first[0] as EditTextInput).value, "one")
        assertTrue(first[1] is PageButtonElement)
        assertTrue(first[2] is ButtonElement)
        assertTrue(first[3] is ButtonElement)
        tabThrough(screen, first)

        screen.onKey(KeyCodes.KEY_PAGE_DOWN, KeyChangeTypes.PRESS)
        val second = screen.narratables().map { it.element as Element }
        assertEquals(second.size, 5)
        assertEquals((second[0] as EditTextInput).value, "two")
        assertTrue(second[1] is PageButtonElement)
        assertTrue(second[2] is PageButtonElement)
        assertTrue(second[3] is ButtonElement)
        assertTrue(second[4] is ButtonElement)
        tabThrough(screen, second)
    }

    /** The book signing screen tabs through its title box, enabled Sign and Cancel. */
    fun `tab order on book sign screen is unchanged`() {
        val renderer = renderer()
        val editor = BookEditScreen(renderer, Hands.MAIN, listOf("one")).apply { forceSilentApply() }
        val screen = BookSignScreen(renderer, editor)
        screen.forceSilentApply()
        screen.onCharPress('T'.code)
        val elements = screen.narratables().map { it.element as Element }
        assertEquals(elements.size, 3)
        assertEquals((elements[0] as EditTextInput).value, "T")
        assertTrue(elements[1] is ButtonElement)
        assertTrue(elements[2] is ButtonElement)
        tabThrough(screen, elements)
    }

    /** The command block editor tabs through its command box, output and mode toggles, Done and Cancel. */
    fun `tab order on command block screen is unchanged`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        session.commandDispatcher = CommandDispatcher()
        val state = session.registries.block[minecraft("command_block")]?.states?.default ?: TestBlocks.TestBlock(minecraft("command_block")).states.default
        val entity = CommandBlockEntity(session, BlockPosition(0, 0, 0), state)
        val screen = CommandBlockScreen(renderer, entity, CommandBlockEditor(session, entity))
        screen.forceSilentApply()
        renderer.scaledSize = renderer.scaledSize + Vec2f(10.0f, 0.0f)
        screen.forceSilentApply()
        val elements = screen.narratables().map { it.element as Element }
        assertEquals(elements.size, 7)
        assertTrue(elements[0] is EditTextInput)
        assertTrue(elements[1] is EditCycleButton<*>)
        assertEquals((elements[1] as AbstractButtonElement).textElement.chatComponent.message, "O")
        assertTrue(elements[2] is EditCycleButton<*>)
        assertTrue(elements[3] is EditCycleButton<*>)
        assertTrue(elements[4] is EditCycleButton<*>)
        assertEquals((elements[5] as AbstractButtonElement).textElement.chatComponent.message, screen.translate("gui.done").plain)
        assertEquals((elements[6] as AbstractButtonElement).textElement.chatComponent.message, screen.translate("gui.cancel").plain)
        tabThrough(screen, elements)
    }

    fun `text boxes draw their frame sprites and inactive icons are opaque`() {
        val renderer = renderer()
        val sprites = arrayOf("widget/text_field", "widget/text_field_highlighted")
        ScreenSpriteTestUtil.load(renderer.context.requireSession(), renderer, *sprites)
        val screen = ClickScreen(renderer)
        screen.forceSilentApply()
        fun frames() = ScreenSpriteTestUtil.drawn(renderer, RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }, *sprites).map { it.first }.distinct()
        screen.box.bordered = true
        screen.focus(screen.box)
        assertEquals(frames(), listOf(sprites[1]))
        screen.focus(null)
        assertEquals(frames(), listOf(sprites[0]))

        val icon = RecordingGuiConsumer().also { IconButtonElement(renderer, sprites[0], 16, 16, disabled = true) {}.forceRender(Vec2f.EMPTY, it, null) }
        assertTrue(icon.quads.isNotEmpty() && icon.quads.all { it.options == null })
    }
}
