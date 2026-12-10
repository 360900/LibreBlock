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

package org.libreblock.client

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.language.IntegratedLanguage
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class DisconnectMessagesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun loadLanguage() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
            IntegratedLanguage.load("en_us")
        }
    }

    @Test
    fun `connection refused`() {
        val message = DisconnectMessages.of(ConnectException("Connection refused"))

        assertEquals("Failed to connect to the server", message.title.message)
        assertEquals("Connection refused", message.reason.message)
    }

    @Test
    fun `unknown host`() {
        val message = DisconnectMessages.of(UnknownHostException("example.invalid"))

        assertEquals("Failed to connect to the server", message.title.message)
        assertEquals("Unknown host", message.reason.message)
    }

    @Test
    fun `no route to host`() {
        val message = DisconnectMessages.of(NoRouteToHostException())

        assertEquals("Failed to connect to the server", message.title.message)
        assertEquals("No route to host", message.reason.message)
    }

    @Test
    fun `timeout is a lost connection`() {
        val message = DisconnectMessages.of(SocketTimeoutException())

        assertEquals("Connection Lost", message.title.message)
        assertEquals("Timed out", message.reason.message)
    }

    @Test
    fun `unknown errors never leak exception text`() {
        val message = DisconnectMessages.of(RuntimeException("boom"))

        assertEquals("Failed to connect to the server", message.title.message)
        assertEquals("An unexpected error occurred", message.reason.message)
    }

    @Test
    fun `uses the known cause`() {
        val message = DisconnectMessages.of(RuntimeException("wrapper", ConnectException("Connection refused")))

        assertEquals("Connection refused", message.reason.message)
    }
}
