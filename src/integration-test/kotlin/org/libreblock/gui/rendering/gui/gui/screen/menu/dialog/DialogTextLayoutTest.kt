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

package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import de.bixilon.kmath.vec.vec2.f.UnsafeVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.text.mark.MarkTextElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.dragged.DraggedManager
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.BackupConfirmScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File

/** Dialog checkbox labels and dialog geometry: placement, root style of the ellipsis, reflow after a font change, text hover under a still pointer. */
@Test(groups = ["gui"])
class DialogTextLayoutTest {

    /** Every glyph [advance] wide, the full stop [dot] wide. */
    private class FixedFont(private val advance: Float, private val dot: Float = advance) : FontType {
        private val glyph = DummyCodePointRenderer(advance = advance)
        private val wide = DummyCodePointRenderer(advance = dot)
        override fun get(codePoint: Int): CodePointRenderer = if (codePoint == '.'.code) wide else glyph
    }

    private fun renderer(session: PlaySession = SessionTestUtil.createSession(), font: FontType = FixedFont(4.0f)): GUIRenderer {
        val renderer = GuiRenderTestUtil.create(session)
        renderer.context.font = FontManager(font)
        renderer::gui.forceSet(GUIManager(renderer))
        renderer::preedit.forceSet(PreeditLayer(renderer))
        renderer::popper.forceSet(PopperManager(renderer))
        renderer::dragged.forceSet(DraggedManager(renderer))
        renderer::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
        return renderer
    }

    /** New fonts, as a resource reload installs them. */
    private fun reload(renderer: GUIRenderer, font: FontType) {
        renderer.context.font = FontManager(font)
        renderer.context.fontRevision++
    }

    private fun field(target: Any, type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }.get(target)

    private fun label(checkbox: DialogCheckbox) = field(checkbox, DialogCheckbox::class.java, "label") as TextElement

    private fun draw(checkbox: DialogCheckbox) = RecordingGuiConsumer().also { checkbox.forceRender(Vec2f.EMPTY, it, null) }.chars

    /** The glyph tops of plain dialog text drawn at the origin, to tell glyph insets apart from placement. */
    private fun origin(renderer: GUIRenderer): Vec2f {
        val chars = RecordingGuiConsumer().also { TextElement(renderer, TextComponent("abc"), background = null, properties = DIALOG_TEXT).forceRender(Vec2f.EMPTY, it, null) }.chars
        return Vec2f(chars.minOf { it.start.x }, chars.minOf { it.start.y })
    }

    fun `one line label sits right of the box and four below its top`() {
        val renderer = renderer()
        val checkbox = DialogCheckbox(renderer, TextComponent("abc"), false)
        assertEquals(checkbox.size, Vec2f(21 + 12, 17))
        val chars = draw(checkbox)
        val origin = origin(renderer)
        assertEquals(Vec2f(chars.minOf { it.start.x }, chars.minOf { it.start.y }), Vec2f(origin.x + 21, origin.y + 4))
    }

    fun `server label with an empty styled root ends its second line with the root style`() {
        val renderer = renderer(font = FixedFont(4.0f, dot = 7.0f))
        val content = ChatComponent.ofTree(mapOf(
            "text" to "", "color" to "#FF0000", "bold" to true,
            "extra" to listOf(mapOf("text" to "abcdefgh\nijklmnopqrst\nuvw", "color" to "#0000FF", "bold" to false)),
        ), null, null, false)
        val checkbox = DialogCheckbox(renderer, content, false)
        assertEquals(checkbox.size.y, 18.0f)

        val pieces = TextLayout.pieces(label(checkbox).chatComponent).filter { it.message.isNotBlank() }
        val ellipsis = pieces.last()
        assertEquals(ellipsis.message, TextLayout.ELLIPSIS)
        assertEquals(ellipsis.color?.rgb, 0xFF0000)
        assertTrue(FormattingCodes.BOLD in ellipsis.formatting)
        val text = pieces.dropLast(1)
        assertTrue(text.all { it.color?.rgb == 0x0000FF && FormattingCodes.BOLD !in it.formatting }, text.toString())
        assertEquals(text.joinToString("") { it.message }, "abcdefgh" + "ijklmn", text.toString())

        val chars = draw(checkbox)
        val red = chars.filter { it.tint.rgb == 0xFF0000 }
        val blue = chars.filter { it.tint.rgb == 0x0000FF }
        assertEquals(blue.map { it.start.y }.distinct().size, 2, chars.toString())
        // bold glyphs are drawn a tenth of a pixel larger on every side
        val second = blue.maxOf { it.start.y }
        assertTrue(red.isNotEmpty() && red.all { Math.round(it.start.y).toFloat() == second }, chars.toString())
        assertTrue(red.minOf { it.start.x } >= blue.filter { it.start.y == second }.maxOf { it.end.x } - 0.1f - 1.0E-4f, chars.toString())
        assertTrue(chars.all { it.start.y < second + 9 - 0.5f }, "a third row was drawn: $chars")
    }

    fun `coloured backup translation stays grey`() {
        val session = SessionTestUtil.createSession()
        session.language = LanguageFile("test", Namespaces.MINECRAFT, mutableMapOf("selectWorld.backupEraseCache" to "§cwipe"))
        val renderer = renderer(session)
        val screen = BackupConfirmScreen(renderer, TextComponent("t"), TextComponent("m"), checkbox = true, onCancel = {}, onProceed = { _, _ -> })
        val checkbox = screen.eraseCache!!
        val red = ChatColors.RED.rgb
        assertTrue(TextLayout.pieces(label(checkbox).chatComponent).any { it.color?.rgb == red }, "the translation should carry its own colour")
        val tints = draw(checkbox).map { it.tint.rgb }.toSet()
        assertTrue(HudCanvas.argb(WorldListSpec.CHECKBOX_LABEL).rgb in tints, tints.toString())
        assertFalse(red in tints, tints.toString())
    }

    fun `checkbox reflows after a font change and keeps its state`() {
        val renderer = renderer(font = FixedFont(2.0f))
        val checkbox = DialogCheckbox(renderer, TextComponent("abc"), false)
        checkbox.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(checkbox.size.x, 27.0f)
        reload(renderer, FixedFont(5.0f))
        checkbox.forceSilentApply()
        assertEquals(checkbox.size, Vec2f(36, 17))
        assertTrue(checkbox.checked)
    }

    private fun dialog(session: PlaySession, vararg fields: Pair<String, Any?>) = DialogCodec.decode(mapOf("type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none") + fields, session.registries, session.languageView)

    private fun positions(screen: DialogScreen) = field(screen, DialogScreen::class.java, "positions") as Map<*, *>

    private fun body(screen: DialogScreen) = field(screen, DialogScreen::class.java, "body") as List<*>

    fun `dialog body is laid out again after a font change`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session, FixedFont(2.0f))
        val screen = DialogScreen(renderer, dialog(session, "inputs" to listOf(mapOf("type" to "minecraft:boolean", "key" to "b", "label" to "abc"))), session)
        val checkbox = body(screen).filterIsInstance<DialogCheckbox>().single()
        checkbox.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)
        val width = screen.size.x.toInt()
        assertEquals((positions(screen)[checkbox] as Vec2f).x, ((width - (27 + 20)) / 2 + 10).toFloat())
        reload(renderer, FixedFont(5.0f))
        screen.forceSilentApply()
        assertEquals(checkbox.size.x, 36.0f)
        assertEquals((positions(screen)[checkbox] as Vec2f).x, ((width - (36 + 20)) / 2 + 10).toFloat())
        assertTrue(checkbox.checked)
    }

    /** A tall message whose first line has a hover text, then plain messages, so the body scrolls. */
    private fun hoverDialog(session: PlaySession) = dialog(session, "body" to listOf(mapOf("type" to "minecraft:plain_message", "contents" to mapOf("text" to "", "extra" to listOf(
        mapOf("text" to "hhhh", "hover_event" to mapOf("action" to "show_text", "value" to "tip")),
        mapOf("text" to "\npppp\npppp\npppp"),
    )))) + List(10) { mapOf("type" to "minecraft:plain_message", "contents" to "pppp") })

    private fun activeText(screen: DialogScreen): TextComponent? {
        val message = body(screen).filterIsInstance<DialogMessageElement>().first()
        return field(field(message, DialogMessageElement::class.java, "text")!!, TextElement::class.java, "activeElement") as TextComponent?
    }

    /** A still pointer over the first text line of the first message. */
    private fun point(screen: DialogScreen): Vec2f {
        val message = body(screen).filterIsInstance<DialogMessageElement>().first()
        val layout = field(screen, DialogScreen::class.java, "layout") as DialogLogic.Layout
        val position = positions(screen)[message] as Vec2f
        return Vec2f(position.x + message.width / 2, layout.contentY + position.y + DialogLogic.MESSAGE_PADDING + 4)
    }

    fun `text hover follows the wheel under a still pointer`() {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), hoverDialog(session), session)
        val point = point(screen)
        screen.onMouseMove(point, point)
        assertNotNull(activeText(screen)?.hoverEvent)
        screen.onScroll(point, Vec2f(0.0f, -1.0f))
        assertEquals(activeText(screen)?.message, "pppp")
        assertNull(activeText(screen)?.hoverEvent)
        screen.onScroll(point, Vec2f(0.0f, 1.0f))
        assertNotNull(activeText(screen)?.hoverEvent)
    }

    fun `wheel scrolls only inside the viewport including both side reserves`() {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), hoverDialog(session), session)
        val down = Vec2f(0, -1)
        fun offset() = field(screen, DialogScreen::class.java, "scroll")

        for (point in listOf(Vec2f(198, 16), Vec2f(219, 16), Vec2f(213, 219), Vec2f(102.5f, 100.0f), Vec2f(323, 100), Vec2f(213, 207))) {
            screen.onScroll(point, down)
            assertEquals(offset(), 0.0, "wheel at $point")
        }
        for ((index, point) in listOf(Vec2f(103, 33), Vec2f(213, 80), Vec2f(320, 100)).withIndex()) {
            assertTrue(screen.onScroll(point, down))
            assertEquals(offset(), (index + 1) * 10.0, "wheel at $point")
        }
    }

    fun `only body text click events run through the dialog`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val network = session.connection as TestNetwork
        val link = mapOf("text" to "Link", "click_event" to mapOf("action" to "custom", "id" to "libreblock:dialog_test"))
        val input = mapOf("type" to "minecraft:text", "key" to "text", "label" to link)
        val message = mapOf("type" to "minecraft:plain_message", "contents" to link)
        val item = mapOf("type" to "minecraft:item", "item" to "minecraft:stone", "description" to link)

        for ((body, point) in listOf(message to Vec2f(213, 71), item to Vec2f(222, 71))) {
            DialogScreens.open(renderer, dialog(session, "body" to body, "inputs" to listOf(input), "after_action" to "wait_for_response"))
            val screen = renderer.gui.screens.single() as DialogScreen
            val label = Vec2f(115, 94)
            screen.onMouseMove(label, label)
            renderer.updateCursor()
            screen.onMouseAction(label, MouseButtons.LEFT, MouseActions.PRESS, 1)
            assertNull(network.take(), "input label sent a click action")
            assertEquals(renderer.gui.screens, listOf(screen))
            assertEquals(renderer.context.window.cursorShape, CursorShapes.ARROW)

            screen.onMouseMove(point, point)
            renderer.updateCursor()
            assertEquals(renderer.context.window.cursorShape, CursorShapes.HAND)
            screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1)
            assertEquals((network.take() as CustomClickActionC2SP).id, libreblock("dialog_test"))
            assertTrue(renderer.gui.screens.single() is WaitingScreen)
        }
    }

    fun `text hover follows keyboard scrolling and relayout under a still pointer`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val screen = DialogScreen(renderer, hoverDialog(session), session)
        val point = point(screen)
        screen.onMouseMove(point, point)
        assertNotNull(activeText(screen)?.hoverEvent)
        // Tab past the warning button to the last message, below the view: the body scrolls to it
        repeat(1 + 11) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        assertTrue(field(screen, DialogScreen::class.java, "scroll") as Double > 0.0)
        assertNull(activeText(screen)?.hoverEvent)

        // 4 px glyphs centre the 16 px first line at 92 to 108 of the message; 2 px glyphs at 96 to 104, away from x 93
        reload(renderer, FixedFont(4.0f))
        val fresh = DialogScreen(renderer, hoverDialog(session), session)
        val message = body(fresh).filterIsInstance<DialogMessageElement>().first()
        val still = Vec2f((positions(fresh)[message] as Vec2f).x + 93, point(fresh).y)
        fresh.onMouseMove(still, still)
        assertNotNull(activeText(fresh)?.hoverEvent)
        reload(renderer, FixedFont(2.0f))
        fresh.forceSilentApply()
        assertNull(activeText(fresh))
    }

    fun `a message taller than the window keeps its full height and scrolls to its end`() {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), dialog(session, "body" to listOf((1..80).joinToString("\n") { "p" }, "end").map { mapOf("type" to "minecraft:plain_message", "contents" to it) }), session)
        val (tall, end) = body(screen).filterIsInstance<DialogMessageElement>()
        assertEquals(tall.size, Vec2f(200, 9 * 80 + 8))
        assertEquals((positions(screen)[end] as Vec2f).y, 9 * 80 + 8 + 10.0f)
        val layout = field(screen, DialogScreen::class.java, "layout") as DialogLogic.Layout
        assertEquals(layout.maxScroll, 728 + 10 + 17 - layout.view)
    }

    private fun DialogScreen.drawn(): List<Pair<Vec2f, Vec2f>> = RecordingGuiConsumer().also { forceRender(Vec2f.EMPTY, it, null) }.quads.map { it.start to it.end }

    private fun assertScrollsPast(screen: DialogScreen, element: Element, size: Vec2f) {
        assertEquals(element.size, size)
        val end = body(screen).last() as Element
        assertEquals((positions(screen)[end] as Vec2f).y, size.y + 10.0f)
        val layout = field(screen, DialogScreen::class.java, "layout") as DialogLogic.Layout
        assertEquals(layout.maxScroll, size.y.toInt() + 10 + end.size.y.toInt() - layout.view)
        repeat(100) { screen.onScroll(Vec2f(213, 100), Vec2f(0.0f, -1.0f)) }
        assertEquals(field(screen, DialogScreen::class.java, "scroll"), layout.maxScroll.toDouble())
    }

    fun `a text input taller than the window keeps its full size and scrolls to its end`() {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), dialog(session, "inputs" to listOf(
            mapOf("type" to "minecraft:text", "key" to "a", "label" to "a", "label_visible" to 0.toByte(), "width" to 600, "multiline" to mapOf("height" to 512)),
            mapOf("type" to "minecraft:boolean", "key" to "b", "label" to "b"),
        )), session)
        val box = body(screen).filterIsInstance<DialogEditBox>().single()
        assertScrollsPast(screen, box, Vec2f(600, 512))
        assertEquals((positions(screen)[box] as Vec2f).x, ((427 - 620) / 2 + 10).toFloat())
    }

    fun `a text input larger than the window wraps at its own width and keeps all lines and the caret`() {
        val session = SessionTestUtil.createSession()
        // 60 lines of 9 px, the wide one 560 px: past the window's 427 but inside the box's 592
        val lines = List(60) { if (it == 1) "w".repeat(140) else "line" }
        val initial = lines.joinToString("\n")
        val screen = DialogScreen(renderer(session), dialog(session, "inputs" to listOf(
            mapOf("type" to "minecraft:text", "key" to "a", "label" to "a", "label_visible" to 0.toByte(), "width" to 600, "max_length" to 1000, "initial" to initial, "multiline" to mapOf("height" to 512)),
        )), session)
        val box = body(screen).filterIsInstance<DialogEditBox>().single()
        val input = field(box, DialogEditBox::class.java, "input") as TextInputElement
        val text = field(input, TextInputElement::class.java, "textElement") as TextElement
        fun scroll() = (field(box, DialogEditBox::class.java, "scrollbar") as ScrollArea).amount
        fun caret() = (field(input, TextInputElement::class.java, "cursorOffset") as UnsafeVec2f).let { Vec2f(it.x, it.y) }
        fun rows() = text.info.lines.map { it.text.message }

        assertEquals(rows(), lines)
        assertEquals(text.info.lines[1].width, 560.0f)
        assertEquals(caret(), Vec2f(16, 59 * 9))
        // content 60 * 9 + 8 in a height of 512
        assertEquals(scroll(), 36.0)
        val drawn = RecordingGuiConsumer().also { box.forceRender(Vec2f.EMPTY, it, null) }.chars
        assertTrue(drawn.maxOf { it.end.y } > 4 + 59 * 9 - 36, drawn.toString())

        // typing lays the text out again, now below the screen
        input.insert("s")
        assertEquals(rows(), lines.dropLast(1) + "lines")
        assertEquals(caret(), Vec2f(20, 59 * 9))

        // a click past the window's height and one past its width land on the pointed character
        box.onMouseAction(Vec2f(4 + 8, 4 + 50 * 9 + 4 - 36), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(input._pointer, lines.take(50).sumOf { it.length + 1 } + 2)
        assertEquals(caret(), Vec2f(8, 50 * 9))
        box.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 100.0f))
        assertEquals(scroll(), 0.0)
        box.onMouseAction(Vec2f(4 + 480, 4 + 9 + 4), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(input._pointer, 5 + 120)
        assertEquals(caret(), Vec2f(480, 9))

        // the selection of the wide line reaches its end
        text as MarkTextElement
        text.mark(5, 5 + 140)
        val marked = RecordingGuiConsumer().also { text.forceRender(Vec2f.EMPTY, it, null) }.quads
        assertEquals(marked.maxOf { it.end.x }, 560.0f)
    }

    private fun singleLine(initial: String): DialogEditBox {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), dialog(session, "inputs" to listOf(
            mapOf("type" to "minecraft:text", "key" to "a", "label" to "a", "label_visible" to 0.toByte(), "width" to 600, "max_length" to 1000, "initial" to initial),
        )), session)
        return body(screen).filterIsInstance<DialogEditBox>().single()
    }

    private fun input(box: DialogEditBox) = field(box, DialogEditBox::class.java, "input") as TextInputElement

    private fun draw(box: DialogEditBox) = RecordingGuiConsumer().also { box.forceRender(Vec2f.EMPTY, it, null) }

    /** The drawn glyphs of one line without their shadows, which are drawn lower. */
    private fun RecordingGuiConsumer.glyphs() = chars.minOf { it.start.y }.let { top -> chars.filter { it.start.y == top } }

    fun `a single line text input wider than the window draws its text and caret past the window`() {
        // 560 px of text: past the window's 427 but inside the box's 592
        val box = singleLine("w".repeat(140))
        val input = input(box)
        assertEquals(box.size, Vec2f(600, 20))
        val inset = origin(box.guiRenderer).x
        val text = draw(box).glyphs()
        assertEquals(text.map { it.start.x - inset }, List(140) { 4.0f + it * 4 })

        // the caret after the text, a pixel right of it
        input.clock = { 0L }
        box.focused = true
        val appended = draw(box).glyphs()
        assertEquals(appended.size, 141)
        assertEquals(appended.last().start.x - inset, 4.0f + 560 + 1)

        // a click past the window's width puts the bar before the pointed character
        box.onMouseAction(Vec2f(4 + 480, 10), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(input._pointer, 120)
        val drawn = draw(box)
        assertEquals(drawn.glyphs().size, 140)
        assertTrue(drawn.quads.any { it.start == Vec2f(4 + 480, 5) && it.end == Vec2f(4 + 480 + 1, 5 + 11) }, drawn.quads.toString())
    }

    fun `a single line text input wider than the window scrolls at its own width`() {
        val box = singleLine("w".repeat(200))
        val inset = origin(box.guiRenderer).x
        assertEquals(input(box).viewStart, 200 - 148)
        assertEquals(draw(box).glyphs().map { it.start.x - inset }, List(148) { 4.0f + it * 4 })
    }

    fun `an item body taller than the window keeps its full size and scrolls to its end`() {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), dialog(session, "body" to listOf(
            mapOf("type" to "minecraft:item", "item" to "minecraft:stone", "width" to 256, "height" to 256),
            mapOf("type" to "minecraft:plain_message", "contents" to "end"),
        )), session)
        assertScrollsPast(screen, body(screen).filterIsInstance<DialogItemElement>().single(), Vec2f(256, 256))
    }

    fun `buttons and sliders wider than the window are drawn whole with their label on one line`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val label = List(30) { "word" }.joinToString(" ")
        val screen = DialogScreen(renderer, dialog(session, "action" to mapOf("label" to label, "width" to 1024), "inputs" to listOf(
            mapOf("type" to "minecraft:single_option", "key" to "a", "label" to "a", "label_visible" to 0.toByte(), "width" to 1000, "options" to listOf(label)),
            mapOf("type" to "minecraft:number_range", "key" to "b", "label" to label, "width" to 900, "start" to 0.0f, "end" to 1.0f),
        )), session)
        val option = body(screen).filterIsInstance<DialogCycleButton>().single()
        val slider = body(screen).filterIsInstance<SliderElement>().single()
        val button = screen.buttons.single()
        assertEquals(listOf(option.size, slider.size, button.size), listOf(Vec2f(1000, 20), Vec2f(900, 20), Vec2f(1024, 20)))
        assertEquals(listOf(option.textElement, button.textElement).map { it.size.x }, listOf(149 * 4.0f, 149 * 4.0f))
        assertEquals(listOf(option.textElement, slider.textElement, button.textElement).map { it.info.lines.size }, listOf(1, 1, 1))
        // body and footer are centred, reaching past both window edges
        assertEquals((positions(screen)[option] as Vec2f).x, ((427 - 1020) / 2 + 10).toFloat())
        assertEquals((positions(screen)[button] as Vec2f).x, ((427 - 1024) / 2).toFloat())
        val widths = screen.drawn().map { (start, end) -> end.x - start.x }
        for (width in listOf(1000.0f, 900.0f, 1024.0f)) assertTrue(width in widths, widths.toString())
    }

    fun `a title wider than the window stays on one line and moves the warning button`() {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), dialog(session, "title" to List(30) { "word" }.joinToString(" ")), session)
        val title = field(screen, DialogScreen::class.java, "title") as TextElement
        assertEquals(title.size, Vec2f(149 * 4, 9))
        assertEquals(positions(screen)[title], Vec2f(0, 13))
        assertEquals(positions(screen)[field(screen, DialogScreen::class.java, "warning")], Vec2f(427 - 40, 5))
    }

    /** A focused multi-line box with 60 units of text width and glyphs 6 wide. */
    private fun multiLine(value: String, limit: Int = 100) = DialogEditBox(renderer(font = FixedFont(6.0f)), 68, 100, limit, value, true, null, TextComponent(""), TextComponent("")) { TextComponent("") }.apply { focused = true }

    @Suppress("UNCHECKED_CAST")
    private fun DialogEditBox.holding(vararg held: KeyCodes, action: () -> Unit): Int {
        val pressed = field(input(this).guiRenderer.context.input, InputManager::class.java, "pressed") as MutableSet<KeyCodes>
        pressed += held
        action()
        pressed -= held.toSet()
        return input(this)._pointer
    }

    private fun DialogEditBox.press(key: KeyCodes, vararg held: KeyCodes) = holding(*held) { onKey(key, KeyChangeTypes.PRESS) }

    private fun DialogEditBox.click(x: Float, vararg held: KeyCodes) = holding(*held) { onMouseAction(Vec2f(x, 5.0f), MouseButtons.LEFT, MouseActions.PRESS, 1) }

    private fun selected(box: DialogEditBox) = (field(input(box), TextInputElement::class.java, "textElement") as MarkTextElement).markedText

    fun `multi-line keys move by wrapped line and keep the pixel column`() {
        val box = multiLine("hello world again")
        val keys = listOf(KeyCodes.KEY_UP to 11, KeyCodes.KEY_UP to 5, KeyCodes.KEY_DOWN to 11, KeyCodes.KEY_HOME to 6, KeyCodes.KEY_END to 11, KeyCodes.KEY_PAGE_DOWN to 17, KeyCodes.KEY_PAGE_UP to 0)
        for ((key, cursor) in keys) assertEquals(box.press(key), cursor, "$key")
    }

    fun `multi-line boxes edit by unit and by whitespace separated word`() {
        val box = multiLine("hello world again")
        assertEquals(box.press(KeyCodes.KEY_BACKSPACE, KeyCodes.KEY_LEFT_CONTROL), 12)
        assertEquals(box.value, "hello world ")
        val lines = multiLine("foo\nbar")
        assertEquals(lines.press(KeyCodes.KEY_LEFT, KeyCodes.KEY_LEFT_CONTROL), 4)
        lines.onMouseAction(Vec2f(5.0f, 14.0f), MouseButtons.LEFT, MouseActions.PRESS, 2)
        lines.onCharPress('x'.code)
        assertEquals(lines.value, "foo\nx")
        assertEquals(multiLine("a\uD83D\uDE00").press(KeyCodes.KEY_LEFT), 2)
    }

    fun `control with down keeps the cursor and with home jumps to the start`() {
        val box = multiLine("hello world again")
        assertEquals(box.press(KeyCodes.KEY_UP), 11)
        assertEquals(box.press(KeyCodes.KEY_DOWN, KeyCodes.KEY_LEFT_CONTROL), 11)
        assertEquals(box.press(KeyCodes.KEY_HOME, KeyCodes.KEY_LEFT_CONTROL), 0)
    }

    fun `typing over a selection at the character limit only removes it`() {
        val box = multiLine("abcdefghij", limit = 10)
        assertEquals(box.click(4.0f + 12), 2)
        assertEquals(box.click(4.0f + 24, KeyCodes.KEY_LEFT_SHIFT), 4)
        assertEquals(selected(box), "cd")
        box.onCharPress('X'.code)
        assertEquals(box.value, "abefghij")
        assertEquals(input(box)._pointer, 2)
        box.onCharPress('X'.code)
        assertEquals(box.value, "abXefghij")
    }

    fun `multi-line boxes select all, copy, paste filtered text and delete a selected line feed`() {
        val previous = SystemUtil.api
        var clipboard = ""
        SystemUtil.api = object : SystemAPI {
            override fun openURL(url: String) = Unit
            override fun openFile(file: File) = Unit
            override fun getClipboard() = clipboard
            override fun setClipboard(data: String) {
                clipboard = data
            }
        }
        try {
            val box = multiLine("ab\nc")
            assertEquals(box.press(KeyCodes.KEY_LEFT), 3)
            assertEquals(box.press(KeyCodes.KEY_A, KeyCodes.KEY_LEFT_CONTROL), 4)
            assertEquals(selected(box), "ab\nc")
            box.press(KeyCodes.KEY_C, KeyCodes.KEY_LEFT_CONTROL)
            assertEquals(clipboard, "ab\nc")
            assertEquals(box.value, "ab\nc")

            clipboard = "x\ny\u00A7\u0007"
            assertEquals(box.press(KeyCodes.KEY_V, KeyCodes.KEY_LEFT_CONTROL), 3)
            assertEquals(box.value, "x\ny")

            assertEquals(box.press(KeyCodes.KEY_LEFT), 2)
            assertEquals(box.press(KeyCodes.KEY_LEFT, KeyCodes.KEY_LEFT_SHIFT), 1)
            assertEquals(selected(box), "\n")
            assertEquals(box.press(KeyCodes.KEY_DELETE), 1)
            assertEquals(box.value, "xy")
        } finally {
            SystemUtil.api = previous
        }
    }
}
