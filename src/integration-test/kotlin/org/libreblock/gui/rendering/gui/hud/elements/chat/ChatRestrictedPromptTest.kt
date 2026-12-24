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
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.DummyGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The restricted prompt of the chat screen, shown only for the player's own chat visibility option. */
@Test(groups = ["rendering"])
class ChatRestrictedPromptTest {
    private lateinit var context: RenderContext
    private lateinit var chat: ChatElement

    private class Recorder : DummyGuiVertexConsumer() {
        val quads = ArrayList<FloatArray>()

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += floatArrayOf(startX, startY, endX, endY)
        }

        override fun addChar(start: Vec2f, end: Vec2f, index: Int) = Unit
    }

    private class Sizing(recorder: Recorder) : GuiVertexConsumer by recorder {
        override fun ensureSize(primitives: Int) = Unit
    }

    private fun run(mode: ChatModes, width: Float = 320.0f, test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        profiles.gui.chat.chatMode = mode
        profiles.gui.chat.width = width
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            context = client.context
            var error: Throwable? = null
            val ran = context.rendering.runOnRenderThread {
                context.session = createSession()
                try {
                    chat = ChatElement(context.renderer[GUIRenderer]!!)
                    chat.onOpen()
                    test()
                    chat.onClose()
                } catch (exception: Throwable) {
                    error = exception
                } finally {
                    context.session = null
                }
            }
            assertTrue(ran)
            error?.let { throw it }
        } finally {
            client.stop()
        }
    }

    private fun field(owner: Any, name: String): Any? = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)

    private val prompt get() = field(chat, "restricted")

    @Suppress("UNCHECKED_CAST")
    private val pieces get() = field(prompt!!, "pieces") as List<TextComponent>

    private val full: String get() = context.session!!.language.forceTranslate(minecraft("chat_screen.restricted")).plain

    private fun narration(): List<String> {
        val parts = mutableListOf<String>()
        chat.narrateTitle(object : NarrationOutput {
            override val trigger get() = NarrationTriggers.SYSTEM
            override fun tr(key: String, vararg data: Any?) = key
            override fun add(type: NarrationElements, vararg text: String) { parts += "$type ${text.joinToString()}" }
            override fun nest() = this
        })
        return parts
    }

    private fun usage(): String = narration().single { it.startsWith("${NarrationElements.USAGE} ") }.removePrefix("${NarrationElements.USAGE} ")

    private fun translated(key: String) = context.session!!.language.forceTranslate(minecraft(key)).plain

    fun `full chat has no prompt`() = run(ChatModes.EVERYTHING) {
        assertNull(prompt)
        assertEquals(usage(), translated("chat_screen.usage"))
    }

    fun `the narration speaks the prompt after the usage`() = run(ChatModes.NOTHING) {
        assertEquals(usage(), "${translated("chat_screen.usage")}. ${translated("chat_screen.restricted.narration")}")
    }

    fun `commands-only chat shows the red underlined prompt on a line of its own above the chat`() = run(ChatModes.COMMANDS_ONLY) {
        assertEquals((field(prompt!!, "text") as ChatComponent).plain, full)
        for (piece in pieces) {
            assertEquals(piece.color, ChatColors.RED)
            assertTrue(FormattingCodes.UNDERLINED in piece.formatting)
            assertNull(piece.hoverEvent)
        }
        val recorder = Recorder()
        chat.forceRender(Vec2f.EMPTY, Sizing(recorder), null)
        val bottom = HudSpec.chatBottom(context.renderer[GUIRenderer]!!.scaledSize.y.toInt(), 1.0f)
        val maxWidth = HudSpec.chatMaxWidth(320, 1.0f)
        assertTrue(recorder.quads.any { it.contentEquals(floatArrayOf(2.0f, bottom - 9.0f, maxWidth + 12.0f, bottom.toFloat())) })
    }

    fun `a prompt wider than the chat is clipped with dots and shows the full text on hover`() = run(ChatModes.NOTHING, width = 40.0f) {
        val text = field(prompt!!, "text") as ChatComponent
        assertTrue(TextLayout.width(text, context.font) <= 40)
        assertTrue(text.plain.endsWith("..."))
        assertTrue(full.startsWith(text.plain.removeSuffix("...")))
        val dots = pieces.last()
        assertEquals(dots.message, "...")
        assertNull(dots.hoverEvent)
        assertNull(dots.color)
        val clipped = pieces.first()
        assertEquals(clipped.color, ChatColors.RED)
        assertEquals((clipped.hoverEvent as TextHoverEvent).text.plain, full)
    }

    private fun language(vararg entries: Pair<String, String>) {
        context.session!!.language = LanguageFile("test", Namespaces.MINECRAFT, mutableMapOf(*entries))
        context.fontRevision++
    }

    fun `the prompt shows the new language at once`() = run(ChatModes.COMMANDS_ONLY) {
        assertEquals((field(prompt!!, "text") as ChatComponent).plain, full)
        language("chat_screen.restricted" to "anew")
        chat.forceRender(Vec2f.EMPTY, Sizing(Recorder()), null)
        assertEquals((field(prompt!!, "text") as ChatComponent).plain, "anew")
    }

    @Suppress("UNCHECKED_CAST")
    fun `chat lines take the new language at the next wrap`() = run(ChatModes.EVERYTHING) {
        val session = context.session!!
        val log = field(chat, "log") as ChatLog<ChatComponent, Any>
        fun lines() = log.lines.map { line -> (field(line.content, "pieces") as List<TextComponent>).joinToString("") { it.message } }
        language("line.test" to "old")
        repeat(3) { log.add(ChatComponent.of(mapOf("translate" to "line.test"), session.languageView), ChatLog.Source.SERVER_SYSTEM, null, 0) }
        assertEquals(lines(), List(3) { "old" })
        language("line.test" to "new")
        chat.forceRender(Vec2f.EMPTY, Sizing(Recorder()), null)
        assertEquals(lines(), List(3) { "old" })
        context.environment.profiles.gui.chat.width = 200.0f
        context.queue.work()
        assertEquals(lines(), List(3) { "new" })
    }
}
