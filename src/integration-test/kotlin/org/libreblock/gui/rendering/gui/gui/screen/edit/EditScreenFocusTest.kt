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
import org.libreblock.assets.MemoryAssetsManager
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
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Edit screen button highlight, arrow navigation and click focus. */
@Test(groups = ["gui"])
class EditScreenFocusTest {

    private fun EditTextInput.scrollArea() = EditTextInput::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(this) as ScrollArea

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
        val disabledSlider = add(SliderElement(guiRenderer, "D", 0.0, 1.0, 0.5) {}.apply { disabled = true }, Rect(120, 70, 100, 20))
        override fun layout(width: Int, height: Int, resize: Boolean) = Unit
    }

    private class PageScreen(renderer: GUIRenderer, text: String) : EditScreen(renderer) {
        val page = EditTextInput(guiRenderer, text, EditScreenSpec.PAGE_LENGTH, TextRenderProperties(shadow = false, charSpacing = EditScreen.COMPACT_SPACING), multiline = true).apply {
            prefMaxSize = Vec2f(EditScreenSpec.PAGE_WIDTH.toFloat(), -1.0f)
        }
        override fun layout(width: Int, height: Int, resize: Boolean) {
            clearWidgets()
            focus(add(page, EditScreenSpec.pageEditBox(width)))
        }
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

    /** Only a handled left press focuses: an inactive button and slider and other mouse buttons leave focus alone. */
    fun `inactive button and other mouse buttons do not take focus`() {
        val renderer = renderer()
        val screen = ClickScreen(renderer)
        screen.forceSilentApply()
        screen.focus(screen.box)
        screen.onMouseAction(Vec2f(20.0f, 45.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.box)
        screen.onMouseAction(Vec2f(130.0f, 75.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.box)
        screen.onMouseAction(Vec2f(130.0f, 75.0f), MouseButtons.RIGHT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.box)
        screen.onMouseAction(Vec2f(130.0f, 45.0f), MouseButtons.RIGHT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.box)
        screen.onMouseAction(Vec2f(130.0f, 45.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused, screen.on)
    }

    private fun loadSliderAtlas(renderer: GUIRenderer) {
        val session = renderer.context.requireSession()
        val names = mapOf("track" to Pair("slider", 200), "track_highlighted" to Pair("slider_highlighted", 200), "handle" to Pair("slider_handle", 8), "handle_highlighted" to Pair("slider_handle_highlighted", 8))
        val assets = MemoryAssetsManager()
        names.values.forEachIndexed { index, (name, _) -> assets.push(minecraft("textures/gui/sprites/widget/$name.png"), png(1, 1, 0xFF000000.toInt() or (index + 1) * 0x404040)) }
        session.assets += assets
        val data = hashMapOf<String, Any>()
        for ((key, value) in names) data[key] = mapOf("0" to mapOf("texture" to "gui/sprites/widget/${value.first}", "resolution" to listOf(value.second, 20)))
        renderer.atlas.load(SliderElement.ATLAS, data)
        renderer.atlas.load()
    }

    private fun sliderSprite(renderer: GUIRenderer, recording: RecordingGuiConsumer, key: String): Boolean {
        val element = renderer.atlas[SliderElement.ATLAS]!![key]!!
        return recording.quads.any { quad ->
            quad.texture === element.texture && quad.uvStart.x >= element.uvStart.x - 1e-6f && quad.uvStart.x <= element.uvEnd.x + 1e-6f &&
                quad.uvStart.y >= element.uvStart.y - 1e-6f && quad.uvStart.y <= element.uvEnd.y + 1e-6f
        }
    }

    /** Keyboard focus from arrow navigation highlights the track, but not the handle until adjust mode is entered. */
    fun `a slider focused by arrow navigation highlights its handle only in adjust mode`() {
        val renderer = renderer()
        loadSliderAtlas(renderer)
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        val slider = SliderElement(renderer, "S", 0.0, 1.0, 0.5) {}
        slider.size = Vec2f(100.0f, 20.0f)
        slider.onFocusChange(true)
        slider.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        val focused = RecordingGuiConsumer().also { slider.forceRender(Vec2f.EMPTY, it, null) }
        assertTrue(sliderSprite(renderer, focused, "track_highlighted"))
        assertTrue(sliderSprite(renderer, focused, "handle"))
        assertFalse(sliderSprite(renderer, focused, "handle_highlighted"))
        slider.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        val adjusting = RecordingGuiConsumer().also { slider.forceRender(Vec2f.EMPTY, it, null) }
        assertTrue(sliderSprite(renderer, adjusting, "handle_highlighted"))
        assertFalse(sliderSprite(renderer, adjusting, "track_highlighted"))
    }

    fun `a slider entered during keyboard input shows its cursor once the mouse is used`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        val slider = SliderElement(renderer, "S", 0.0, 1.0, 0.5) {}
        slider.size = Vec2f(100.0f, 20.0f)
        slider.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        renderer.updateCursor()
        assertNotSame(renderer.context.window.cursorShape, CursorShapes.HAND)
        renderer.widgetInput.setType(InputType.MOUSE)
        renderer.updateCursor()
        assertSame(renderer.context.window.cursorShape, CursorShapes.HAND)
    }

    fun `a 15 by 15 icon is placed at three three in a 20 by 20 button`() {
        val renderer = renderer()
        ScreenSpriteTestUtil.load(renderer.context.requireSession(), renderer, "icon/language")
        val recording = RecordingGuiConsumer().also { IconButtonElement(renderer, "icon/language", 15, 15, disabled = true) {}.forceRender(Vec2f.EMPTY, it, null) }
        val quad = ScreenSpriteTestUtil.drawn(renderer, recording, "icon/language").single().second
        assertEquals(quad.start, Vec2f(3.0f, 3.0f))
        assertEquals(quad.end, Vec2f(18.0f, 18.0f))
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

    fun `turning to a long book page scrolls to the cursor at its end`() {
        val renderer = renderer()
        val screen = BookEditScreen(renderer, Hands.MAIN, listOf("short", List(20) { "line$it" }.joinToString("\n")))
        screen.forceSilentApply()
        screen.onKey(KeyCodes.KEY_PAGE_DOWN, KeyChangeTypes.PRESS)
        val page = screen.narratables().first().element as EditTextInput
        assertEquals(page.value, List(20) { "line$it" }.joinToString("\n"))
        assertEquals(page._pointer, page.value.length)
        assertEquals(page.scrollArea().amount, 54.0)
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

    /** A resize restores the title of the last Cancel. */
    fun `resizing the book sign screen drops the typed title`() {
        val renderer = renderer()
        val editor = BookEditScreen(renderer, Hands.MAIN, listOf("one")).apply { forceSilentApply() }
        val screen = editor.signing
        fun title() = screen.narratables().map { it.element }.filterIsInstance<EditTextInput>().single()
        fun sign() = BookSignScreen::class.java.getDeclaredField("sign").apply { isAccessible = true }.get(screen) as ButtonElement
        fun type(text: String) = text.forEach { screen.onCharPress(it.code) }
        fun resize() {
            renderer.scaledSize = renderer.scaledSize + Vec2f(10.0f, 0.0f)
            screen.forceSilentApply()
        }
        screen.forceSilentApply()
        type("abc")
        assertFalse(sign().disabled)
        resize()
        assertEquals(title().value, "")
        assertTrue(sign().disabled)
        assertSame(screen.focused?.element, title())

        type("abc")
        BookSignScreen::class.java.getDeclaredMethod("cancel").apply { isAccessible = true }.invoke(screen)
        assertEquals(screen.savedTitle, "abc")
        screen.onOpen()
        screen.forceSilentApply()
        assertEquals(title().value, "abc")
        type("d")
        assertEquals(title().value, "abcd")
        resize()
        assertEquals(title().value, "abc")
        assertEquals(title()._pointer, 3)
        assertFalse(sign().disabled)
        assertSame(screen.focused?.element, title())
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
        assertEquals(elements.size, 8)
        assertTrue(elements[0] is EditTextInput)
        assertTrue(elements[1] is EditTextInput)
        assertTrue(elements[2] is EditCycleButton<*>)
        assertEquals((elements[2] as AbstractButtonElement).textElement.chatComponent.message, "O")
        assertTrue(elements[3] is EditCycleButton<*>)
        assertTrue(elements[4] is EditCycleButton<*>)
        assertTrue(elements[5] is EditCycleButton<*>)
        assertEquals((elements[6] as AbstractButtonElement).textElement.chatComponent.message, screen.translate("gui.done").plain)
        assertEquals((elements[7] as AbstractButtonElement).textElement.chatComponent.message, screen.translate("gui.cancel").plain)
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

    fun `book reader gets initial keyboard focus and page buttons follow the input type`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val screen = BookViewScreen(renderer, listOf(TextComponent("one"), TextComponent("two")))
        screen.forceSilentApply()
        val first = screen.narratables().first().element
        assertTrue((first as PageButtonElement).forward)
        assertSame(screen.focused?.element, first)
        assertTrue(first.highlighted)
        first.isFocused = false
        assertFalse(first.highlighted)

        renderer.widgetInput.setType(InputType.MOUSE)
        val mouse = BookViewScreen(renderer, listOf(TextComponent("one"), TextComponent("two")))
        mouse.forceSilentApply()
        assertNull(mouse.focused)
        val button = PageButtonElement(renderer, true, false) {}
        button.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        assertTrue(button.highlighted)
        renderer.widgetInput.setType(InputType.NONE)
        assertFalse(button.highlighted)
    }

    fun `previous output box is focusable but not editable`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        session.commandDispatcher = CommandDispatcher()
        val state = session.registries.block[minecraft("command_block")]?.states?.default ?: TestBlocks.TestBlock(minecraft("command_block")).states.default
        val entity = CommandBlockEntity(session, BlockPosition(0, 0, 0), state)
        val editor = CommandBlockEditor(session, entity).apply { previousOutput = "out" }
        val screen = CommandBlockScreen(renderer, entity, editor)
        screen.forceSilentApply()
        val output = screen.narratables().map { it.element }.filterIsInstance<EditTextInput>()[1]
        assertFalse(output.editable)
        val rect = EditScreenSpec.previousOutputBox(screen.width, false)
        screen.onMouseAction(Vec2f(rect.x + 5, rect.y + 5), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused?.element, output)
    }

    fun `long previous output scrolls inside its box on End`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        session.commandDispatcher = CommandDispatcher()
        val state = session.registries.block[minecraft("command_block")]?.states?.default ?: TestBlocks.TestBlock(minecraft("command_block")).states.default
        val entity = CommandBlockEntity(session, BlockPosition(0, 0, 0), state)
        val editor = CommandBlockEditor(session, entity).apply { previousOutput = "x".repeat(200) }
        val screen = CommandBlockScreen(renderer, entity, editor)
        screen.forceSilentApply()
        val output = screen.narratables().map { it.element }.filterIsInstance<EditTextInput>()[1]
        val rect = EditScreenSpec.previousOutputBox(screen.width, false)
        screen.onMouseAction(Vec2f(rect.x + 5, rect.y + 5), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertSame(screen.focused?.element, output)
        screen.onKey(KeyCodes.KEY_HOME, KeyChangeTypes.PRESS)
        assertEquals(output.viewStart, 0)
        screen.onKey(KeyCodes.KEY_END, KeyChangeTypes.PRESS)
        assertTrue(output.viewStart > 0)
    }

    fun `long book page scrolls with scroller sprites and a four pixel wheel step`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        ScreenSpriteTestUtil.load(session, renderer, "widget/scroller", "widget/scroller_background")
        val screen = PageScreen(renderer, List(100) { "k" }.joinToString("\n"))
        screen.forceSilentApply()
        val rect = EditScreenSpec.pageEditBox(screen.width)
        val position = Vec2f(rect.x + rect.width + 2.0f, rect.y + 10.0f)
        assertTrue(screen.onScroll(position, Vec2f(0.0f, -1.0f)))
        assertEquals(screen.page.scrollArea().amount, 4.0)
        screen.onScroll(position, Vec2f(0.0f, -1.0f))
        assertEquals(screen.page.scrollArea().amount, 8.0)
        screen.onScroll(position, Vec2f(0.0f, -1.0f))
        assertEquals(screen.page.scrollArea().amount, 12.0)
        val recording = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }
        val drawn = ScreenSpriteTestUtil.drawn(renderer, recording, "widget/scroller", "widget/scroller_background").map { it.first }.distinct()
        assertTrue(drawn.containsAll(listOf("widget/scroller", "widget/scroller_background")), drawn.toString())
    }

    fun `scroll bar thumb draws its top and bottom edge rows nine sliced`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        val meta = """{"gui":{"scaling":{"type":"nine_slice","width":6,"height":32,"border":1}}}"""
        ScreenSpriteTestUtil.load(session, renderer, mapOf("widget/scroller" to meta, "widget/scroller_background" to meta), "widget/scroller", "widget/scroller_background")
        val screen = PageScreen(renderer, List(24) { "k" }.joinToString("\n"))
        screen.forceSilentApply()
        val bar = screen.page.scrollArea()
        assertEquals(bar.handleHeight, 80)
        val recording = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }
        val element = ScreenSprites[renderer, "widget/scroller"]!!
        val thumb = ScreenSpriteTestUtil.drawn(renderer, recording, "widget/scroller").map { it.second }
        val left = thumb.minOf { it.start.x }
        val right = thumb.maxOf { it.end.x }
        val top = thumb.minOf { it.start.y }
        val bottom = thumb.maxOf { it.end.y }
        assertEquals(right - left, 6.0f)
        assertEquals(bottom - top, 80.0f)
        val uvHeight = element.uvEnd.y - element.uvStart.y
        val topEdge = thumb.singleOrNull { it.start.y == top && it.end.y == top + 1.0f }
        val bottomEdge = thumb.singleOrNull { it.start.y == bottom - 1.0f && it.end.y == bottom }
        assertTrue(topEdge != null && topEdge.start.x == left && topEdge.end.x == right, thumb.toString())
        assertTrue(bottomEdge != null && bottomEdge.start.x == left && bottomEdge.end.x == right, thumb.toString())
        assertEquals(topEdge!!.uvStart.y, element.uvStart.y, 1e-5f)
        assertEquals(topEdge.uvEnd.y, element.uvStart.y + uvHeight / 32.0f, 1e-5f)
        assertEquals(bottomEdge!!.uvStart.y, element.uvStart.y + uvHeight * 31.0f / 32.0f, 1e-5f)
        assertEquals(bottomEdge.uvEnd.y, element.uvEnd.y, 1e-5f)
        assertEquals(thumb.count { it.start.y == top && it.end.y == bottom }, 0)
    }

    fun `book page scroll bar drags from just outside the box`() {
        val screen = PageScreen(renderer(), List(15) { "k" }.joinToString("\n"))
        screen.forceSilentApply()
        val rect = EditScreenSpec.pageEditBox(screen.width)
        val x = rect.x + rect.width + 2.0f
        screen.onMouseAction(Vec2f(x, rect.y + 2.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        screen.onMouseMove(Vec2f(x, rect.y + 11.0f), Vec2f(x, rect.y + 11.0f))
        assertEquals(screen.page.scrollArea().amount, 9.0)
        screen.onMouseAction(Vec2f(x, rect.y + 11.0f), MouseButtons.LEFT, MouseActions.RELEASE, 1)
    }

    fun `hovering a book page scroll bar asks for the scroll cursor`() {
        val renderer = renderer()
        val screen = PageScreen(renderer, List(20) { "k" }.joinToString("\n"))
        screen.forceSilentApply()
        val rect = EditScreenSpec.pageEditBox(screen.width)
        val position = Vec2f(rect.x + rect.width + 2.0f, rect.y + 10.0f)
        screen.onMouseMove(position, position)
        renderer.updateCursor()
        assertSame(renderer.context.window.cursorShape, CursorShapes.HAND)
        screen.onMouseAction(position, MouseButtons.LEFT, MouseActions.PRESS, 1)
        renderer.updateCursor()
        assertSame(renderer.context.window.cursorShape, CursorShapes.VERTICAL_RESIZE)
        screen.onMouseAction(position, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        renderer.updateCursor()
        assertSame(renderer.context.window.cursorShape, CursorShapes.HAND)
    }

    fun `a book page with more lines than the window is laid out to its end`() {
        val renderer = renderer()
        for (text in listOf(List(60) { "k" }.joinToString("\n"), "k".repeat(EditScreenSpec.PAGE_LENGTH))) {
            val opened = BookEditScreen(renderer, Hands.MAIN, listOf(text))
            opened.forceSilentApply()
            assertEquals((opened.narratables().first().element as EditTextInput).scrollArea().contentHeight, 9 * opened.wrappedLines(text, EditScreenSpec.PAGE_WIDTH) + 8)
        }
        val screen = BookEditScreen(renderer, Hands.MAIN, listOf("short", List(60) { "k" }.joinToString("\n")))
        screen.forceSilentApply()
        screen.onKey(KeyCodes.KEY_PAGE_DOWN, KeyChangeTypes.PRESS)
        val page = screen.narratables().first().element as EditTextInput
        val scroll = page.scrollArea()
        assertEquals(scroll.contentHeight, 9 * 60 + 8)
        assertEquals(scroll.amount, scroll.maxScroll.toDouble())
        page.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertEquals(page._pointer, page.value.length - 2)
    }
}
