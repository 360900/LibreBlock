/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.util.logging

import io.netty.handler.timeout.ReadTimeoutException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors

internal class LogTest {

    @Test
    fun `logging a component leaves its colour for later display`() {
        val part = TextComponent("Chat Not Secure")
        val component = BaseComponent(mutableListOf(part))
        Log.logInternal(LogMessageType.CHAT_IN, LogLevels.INFO, null, component)
        Log.await()
        Thread.sleep(50)
        assertNull(part.color)
    }

    @Test
    fun `an error without a stack trace is one line, without an empty one after it`() {
        assertEquals(listOf("io.netty.handler.timeout.ReadTimeoutException"), Log.formatMessage(ReadTimeoutException.INSTANCE).message.lines())
        assertTrue(Log.formatMessage(IllegalStateException("broken")).message.lines().none { it.isBlank() })
    }

    @Test
    fun `sprites are logged as their fallback text`() {
        val sprite = ObjectComponent.AtlasSprite(ObjectComponent.BLOCKS, minecraft("block/stone"))
        val message = Log.formatMessage(BaseComponent(TextComponent("a ").color(ChatColors.RED), ObjectComponent(sprite, sprite.fallback, ChatColors.BLUE)))
        assertEquals("a [block/stone]", message.message)
        assertTrue("[block/stone]" in message.ansi)
        assertEquals(ChatColors.BLUE, (message as BaseComponent).parts.last().let { it as TextComponent }.color)
    }
}
