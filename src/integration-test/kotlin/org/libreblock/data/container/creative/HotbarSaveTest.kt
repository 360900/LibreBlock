/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.creative

import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.chat.ChatNarrator
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.terminal.RunConfiguration
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.nio.file.Files

@Test(groups = ["creative"])
class HotbarSaveTest {
    @Test
    fun `saving a hotbar shows and narrates the overlay message`() {
        val session = CreativeTestUtil.session()
        val shown = mutableListOf<ChatMessage>()
        val spoken = mutableListOf<String>()
        session.events.listen<ChatMessageEvent> { shown += it.message }
        val home = RunConfiguration.home
        val directory = Files.createTempDirectory("libreblock-hotbar")
        try {
            RunConfiguration.home = directory
            session.withGui {
                val narrator = session.profiles.gui.chat.narrator
                val speaker = session.chat.narrator.speaker
                try {
                    session.profiles.gui.chat.narrator = NarratorModes.SYSTEM
                    session.chat.narrator.speaker = ChatNarrator.Speaker { text, _, _ -> spoken += text }
                    InteractionManagerKeys(context.input, session.camera.interactions).register()
                    (context.window as DummyWindow).fire(KeyInputEvent(context, KeyCodes.KEY_C, KeyChangeTypes.PRESS))
                    session.camera.interactions.hotbar.key(0)
                    val message = shown.single()
                    val load = CreativeScreen.keyName(session, CreativeScreen.LOAD_ACTIVATOR)
                    val slot = CreativeScreen.keyName(session, CreativeScreen.hotbarKey(0))
                    val expected = CreativeTooltip.translate(session, CreativeInventory.HOTBAR_SAVED, load, slot).message
                    assertEquals(message.text.message, expected)
                    assertEquals(message.type.position, ChatTextPositions.HOTBAR)
                    assertEquals(spoken, listOf(expected))
                } finally {
                    session.profiles.gui.chat.narrator = narrator
                    session.chat.narrator.speaker = speaker
                }
            }
        } finally {
            RunConfiguration.home = home
            directory.toFile().deleteRecursively()
        }
    }
}
