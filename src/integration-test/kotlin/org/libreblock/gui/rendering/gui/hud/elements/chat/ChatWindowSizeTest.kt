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
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ChatWindowSizeTest {

    fun `a message that comes while the window is tiny wraps at the chat width`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            var error: Throwable? = null
            var normal = emptyList<String>()
            var tiny = emptyList<String>()
            context.rendering.runOnRenderThread {
                context.session = createSession()
                try {
                    val glyph = DummyCodePointRenderer()
                    context.font = FontManager(object : FontType {
                        override fun get(codePoint: Int) = glyph
                    })
                    val gui = context.renderer[GUIRenderer]!!
                    val size = gui.scaledSize
                    fun message(window: Vec2f): List<String> {
                        val chat = ChatElement(gui)
                        chat.onOpen()
                        gui.scaledSize = window
                        @Suppress("UNCHECKED_CAST")
                        val log = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(chat) as ChatLog<ChatComponent, *>
                        log.add(TextComponent("one two three four"), ChatLog.Source.PLAYER, null, 0L)
                        gui.scaledSize = size
                        val recording = RecordingGuiConsumer()
                        chat.forceRender(Vec2f.EMPTY, recording, null)
                        chat.onClose()
                        return recording.chars.map { it.toString() }
                    }
                    normal = message(size)
                    tiny = message(Vec2f(1.0f, 1.0f))
                } catch (exception: Throwable) {
                    error = exception
                } finally {
                    context.session = null
                }
            }
            error?.let { throw it }
            assertEquals(normal.isNotEmpty(), true)
            assertEquals(tiny, normal)
        } finally {
            client.stop()
        }
    }
}
