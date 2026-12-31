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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.events.click.SuggestChatClickEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ChatLineOrderTest {

    private fun language(rightToLeft: Boolean) = object : Translator {
        override val rightToLeft get() = rightToLeft
        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null
    }

    private fun TextElement.drawn(): String {
        size // laid out again for new fonts
        val text = TextElement::class.java.getDeclaredField("layoutText").apply { isAccessible = true }.get(this) as ChatComponent
        return TextVisit.styledPieces(text).joinToString("") { it.message }
    }

    private fun chat(test: RenderContext.(ChatElement, ChatLog<ChatComponent, ChatElement.Line>) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        profiles.gui.chat.width = 40.0f
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            var error: Throwable? = null
            context.rendering.runOnRenderThread {
                context.session = createSession().apply { this::customChatCompletions.forceSet(CustomChatCompletions()) }
                try {
                    context.fonts(5.0f)
                    context.font.language = { language(true) }
                    val chat = ChatElement(context.renderer[GUIRenderer]!!)
                    @Suppress("UNCHECKED_CAST")
                    val log = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(chat) as ChatLog<ChatComponent, ChatElement.Line>
                    context.test(chat, log)
                } catch (exception: Throwable) {
                    error = exception
                } finally {
                    context.session = null
                }
            }
            error?.let { throw it }
        } finally {
            client.stop()
        }
    }

    /** Fonts, loaded again, whose glyphs are [advance] wide */
    private fun RenderContext.fonts(advance: Float) {
        val glyph = DummyCodePointRenderer(advance = advance)
        val language = font.language
        font = FontManager(object : FontType {
            override fun get(codePoint: Int) = glyph
        })
        font.language = language
        fontRevision++
    }

    /** A line keeps the order of its wrap until the chat is wrapped again, for what is drawn and for what is clicked */
    fun `a language change leaves drawn and hit order of wrapped lines alone`() = chat { _, log ->
        log.add(TextComponent("12!"), ChatLog.Source.SERVER_SYSTEM, null, 0L)
        val line = log.lines.single().content
        fun hit() = line.pieces.joinToString("") { it.message }
        assertEquals(line.element.drawn(), "!12")
        assertEquals(hit(), "!12")

        font.language = { language(false) }
        fontRevision++
        assertEquals(line.element.drawn(), "!12")
        assertEquals(hit(), "!12")

        log.refresh(false)
        assertEquals(log.lines.single().content.element.drawn(), "12!")
    }

    /** The commands that clicks on the left and the right edge of each drawn letter suggest, by the colour of the letter, in the order of drawing */
    private fun ChatElement.clicks(): List<Pair<RGBAColor, Set<String>>> {
        val input = ChatElement::class.java.getDeclaredField("input").apply { isAccessible = true }.get(this) as NodeTextInputElement
        val recording = RecordingGuiConsumer().also { forceRender(Vec2f.EMPTY, it, null) }
        val letters = recording.chars.filter { it.tint.rgb in COLORS }
        return letters.map { letter ->
            val y = (letter.start.y + letter.end.y) / 2.0f
            letter.tint to setOf(letter.start.x + 0.25f, letter.end.x - 0.25f).map { x ->
                input.value = ""
                onMouseAction(Vec2f(x, y), MouseButtons.LEFT, MouseActions.PRESS, 1)
                input.value
            }.toSet()
        }
    }

    fun `clicks on a wrapped right to left line hit the letters drawn there, also with other fonts`() = chat { chat, log ->
        fun word(text: String, color: RGBAColor, command: String) = TextComponent(text).color(color).clickEvent(SuggestChatClickEvent(command))
        val text = BaseComponent(
            word("\u05d0\u05d0\u05d0\u05d0\u05d0\u05d0 ", ChatColors.RED, "first"),
            word("\u05d1\u05d1", ChatColors.YELLOW, "second"),
            word("\u05d2\u05d2", ChatColors.GREEN, "third"),
        )
        log.add(text, ChatLog.Source.SERVER_SYSTEM, null, 0L)
        assertEquals(log.lines.size, 2)
        assertTrue(log.lines[0].content.indented)
        chat.onOpen()
        val expected = List(6) { ChatColors.RED.rgb to setOf("first") } + List(2) { ChatColors.GREEN.rgb to setOf("third") } + List(2) { ChatColors.YELLOW.rgb to setOf("second") }
        for (advance in listOf(5.0f, 9.0f, 3.0f)) {
            fonts(advance)
            assertEquals(chat.clicks().map { (color, commands) -> color.rgb to commands }, expected, "$advance")
        }
        chat.onClose()
    }

    fun `a line is measured for hits once per draw, and only while there is a pointer`() = chat { chat, log ->
        log.add(TextComponent("12!"), ChatLog.Source.SERVER_SYSTEM, null, 0L)
        val line = log.lines.single().content
        var count = 0
        line.measured(fontRevision) { ChatElement.Measured(it, 0.0f) { count++; Pair(TextLayout.Bounds(), false) } } // as while a sprite loads
        fun draw(): Int {
            count = 0
            chat.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
            return count
        }
        assertEquals(draw(), 0)
        chat.onOpen()
        assertEquals(draw(), 0)
        val chatProfile = environment.profiles.gui.chat
        val scale = chatProfile.scale
        val bottom = HudSpec.chatBottom(chat.size.y.toInt(), scale)
        val textTop = bottom - HudSpec.chatTextOffset(chatProfile.lineSpacing)
        val point = Vec2f((10.0f + 4.0f) * scale, (textTop + 4.0f) * scale)
        chat.onMouseMove(Vec2f(10.0f, 10.0f), Vec2f(10.0f, 10.0f))
        assertEquals(draw(), 0)
        chat.onMouseMove(point, point)
        assertEquals(draw(), 1)
        count = 0
        chat.onMouseAction(Vec2f(10.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(count, 0)
        chat.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(count, 1)
        chat.onClose()
        assertEquals(draw(), 0)
    }

    private companion object {
        val COLORS = setOf(ChatColors.RED.rgb, ChatColors.YELLOW.rgb, ChatColors.GREEN.rgb)
    }
}
