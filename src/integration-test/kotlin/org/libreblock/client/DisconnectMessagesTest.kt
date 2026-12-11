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

import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import io.netty.handler.timeout.ReadTimeoutException
import java.net.SocketTimeoutException

@Test(groups = ["network"])
class DisconnectMessagesTest {

    fun `read timeout reads as timed out`() {
        val timeout = DisconnectMessages.of(ReadTimeoutException.INSTANCE)
        val expected = DisconnectMessages.of(SocketTimeoutException())
        assertEquals(timeout.title.message, expected.title.message)
        assertEquals(timeout.reason.message, expected.reason.message)
        assertEquals(DisconnectMessages.of(io.netty.handler.codec.DecoderException(ReadTimeoutException.INSTANCE)).reason.message, expected.reason.message)
    }
}
