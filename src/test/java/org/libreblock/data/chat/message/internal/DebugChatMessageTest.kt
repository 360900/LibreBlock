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
 * This software is not affiliated with Mojang AB.
 */

package org.libreblock.data.chat.message.internal

import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.ChatComponent
import kotlin.test.assertEquals

class DebugChatMessageTest {

    @Test
    fun `the terminal keeps the English prefix, a chat names its own`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        try {
            IntegratedLanguage.load("es_es")
            assertEquals("[INTERNAL] [Debug]: Done", DebugChatMessage(ChatComponent.of("Done")).text.message)
            assertEquals("[INTERNAL] [Depuración]: Done", DebugChatMessage(ChatComponent.of("Done"), prefix = DebugChatMessage.prefix(IntegratedLanguage.LANGUAGE)).text.message)
        } finally {
            IntegratedLanguage.load("en_us")
        }
    }
}
