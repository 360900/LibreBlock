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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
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
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.BackupConfirmScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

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
        renderer::popper.forceSet(PopperManager(renderer))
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

    fun `a title wider than the window stays on one line and moves the warning button`() {
        val session = SessionTestUtil.createSession()
        val screen = DialogScreen(renderer(session), dialog(session, "title" to List(30) { "word" }.joinToString(" ")), session)
        val title = field(screen, DialogScreen::class.java, "title") as TextElement
        assertEquals(title.size, Vec2f(149 * 4, 9))
        assertEquals(positions(screen)[title], Vec2f(0, 13))
        assertEquals(positions(screen)[field(screen, DialogScreen::class.java, "warning")], Vec2f(427 - 40, 5))
    }
}
