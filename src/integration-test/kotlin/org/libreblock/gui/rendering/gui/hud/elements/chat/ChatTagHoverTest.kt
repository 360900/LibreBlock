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
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ChatTagHoverTest {
    private var guiWidth = 0

    fun `the tag icon shows while the pointer is over a glyph, not beside one in the line`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        profiles.gui.chat.lineSpacing = 1.0f
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            var error: Throwable? = null
            context.rendering.runOnRenderThread {
                context.session = createSession()
                try {
                    val glyph = DummyCodePointRenderer()
                    context.font = FontManager(object : FontType {
                        override fun get(codePoint: Int) = glyph
                    })
                    val gui = context.renderer[GUIRenderer]!!
                    val chat = ChatElement(gui)
                    chat.onOpen()
                    @Suppress("UNCHECKED_CAST")
                    val log = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(chat) as ChatLog<ChatComponent, *>
                    log.add(TextComponent("aa"), ChatLog.Source.PLAYER, HudSpec.ChatTag.MODIFIED, 0L)

                    val bottom = HudSpec.chatBottom(gui.scaledSize.y.toInt(), 1.0f)
                    fun icons(x: Float, y: Float): Int {
                        chat.onMouseMove(Vec2f(x, y), Vec2f(x, y))
                        val recording = RecordingGuiConsumer()
                        chat.forceRender(Vec2f.EMPTY, recording, null)
                        return recording.quads.count { it.start == Vec2f(18.0f, bottom - 13.0f) && it.end == Vec2f(27.0f, bottom - 4.0f) }
                    }
                    assertEquals(icons(6.0f, bottom - 8.0f), 1)
                    assertEquals(icons(6.0f, bottom - 17.0f), 0)
                    assertEquals(icons(6.0f, bottom - 1.0f), 0)
                    chat.onClose()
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

    private fun tooltipTextWidth(content: ChatComponent, tag: HudSpec.ChatTag?, x: Float): Float {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            var error: Throwable? = null
            var width = 0.0f
            context.rendering.runOnRenderThread {
                context.session = createSession()
                try {
                    val glyph = DummyCodePointRenderer()
                    context.font = FontManager(object : FontType {
                        override fun get(codePoint: Int) = glyph
                    })
                    val gui = context.renderer[GUIRenderer]!!
                    val chat = ChatElement(gui)
                    chat.onOpen()
                    @Suppress("UNCHECKED_CAST")
                    val log = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(chat) as ChatLog<ChatComponent, *>
                    log.add(content, ChatLog.Source.PLAYER, tag, 0L, tagText = LONG)
                    guiWidth = gui.scaledSize.x.toInt()
                    val y = HudSpec.chatBottom(gui.scaledSize.y.toInt(), 1.0f) - 5.0f
                    chat.onMouseMove(Vec2f(x, y), Vec2f(x, y))
                    chat.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
                    val tooltip = ChatElement::class.java.getDeclaredField("tooltip").apply { isAccessible = true }.get(chat) as Pair<*, *>
                    val text = TextPopper::class.java.getDeclaredField("textElement").apply { isAccessible = true }.get(tooltip.second) as TextElement
                    val recording = RecordingGuiConsumer()
                    text.forceRender(Vec2f.EMPTY, recording, null)
                    width = recording.chars.maxOf { it.end.x }
                    chat.onClose()
                } catch (exception: Throwable) {
                    error = exception
                } finally {
                    context.session = null
                }
            }
            error?.let { throw it }
            return width
        } finally {
            client.stop()
        }
    }

    fun `the text of a long hover event wraps at the tooltip width`() {
        val text = TextComponent("aa").apply { hoverEvent = TextHoverEvent(TextComponent(LONG)) }
        val width = tooltipTextWidth(text, null, 6.0f)
        assertTrue(width > 0.0f && width <= ChatLayout.tooltipWidth(guiWidth), "text is $width wide")
    }

    fun `the text of a tag tooltip wraps at 210 pixels`() {
        val width = tooltipTextWidth(TextComponent("aa"), HudSpec.ChatTag.MODIFIED, 1.0f)
        assertTrue(width > 0.0f && width <= 210.0f, "text is $width wide")
    }

    private companion object {
        val LONG = "word ".repeat(200)
    }
}
