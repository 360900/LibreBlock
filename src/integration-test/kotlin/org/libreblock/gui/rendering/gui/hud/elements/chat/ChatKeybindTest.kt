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

import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.KeybindContents
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ChatKeybindTest {

    fun `a chat line names a key bound anew only once the chat is wrapped again`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            var error: Throwable? = null
            context.rendering.runOnRenderThread {
                val session = createSession()
                context.session = session
                val resolver = KeybindContents.resolver
                try {
                    context.font = GuiRenderTestUtil.font()
                    val chat = ChatElement(context.renderer[GUIRenderer]!!)
                    @Suppress("UNCHECKED_CAST")
                    val log = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(chat) as ChatLog<ChatComponent, Any>
                    fun shown() = log.lines.single().content.let { line -> line.javaClass.getDeclaredField("element").apply { isAccessible = true }.get(line) as TextElement }.chatComponent.message
                    val options = context.environment.profiles.gui.chat
                    var bound = "a"
                    KeybindContents.resolver = { if (it == "key.jump") bound else null }
                    log.add(ChatComponent.of(mapOf("keybind" to "key.jump"), session.language), ChatLog.Source.SERVER_SYSTEM, null, 0L)
                    assertEquals(shown(), "a")

                    bound = "b"
                    chat.onOpen()
                    log.scroll(1, 10)
                    chat.forceSilentApply()
                    chat.onClose()
                    assertEquals(shown(), "a")

                    val changes = listOf(
                        { options.width -= 20 },
                        { options.height -= 20 },
                        { options.unfocusedHeight -= 20 },
                        { options.scale = 0.5f },
                        { options.opacity = 0.5f },
                        { options.textBackgroundOpacity = 0.25f },
                        { log.rebuild(ChatLog.Visibility.SYSTEM) },
                        { log.restore(log.snapshot()) },
                    )
                    for ((index, change) in changes.withIndex()) {
                        bound = "key$index"
                        change()
                        context.queue.work()
                        assertEquals(shown(), "key$index")
                    }
                } catch (exception: Throwable) {
                    error = exception
                } finally {
                    KeybindContents.resolver = resolver
                    context.session = null
                }
            }
            error?.let { throw it }
        } finally {
            client.stop()
        }
    }
}
