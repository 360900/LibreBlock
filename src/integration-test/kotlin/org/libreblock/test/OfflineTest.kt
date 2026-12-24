/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.test

import org.libreblock.LibreBlockSIT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test
import org.xbill.DNS.DClass
import org.xbill.DNS.Lookup
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Record
import org.xbill.DNS.Type
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException

/** A test that waits for the network hangs with it. */
class OfflineTest {

    @Test
    fun `a host name fails at once`() {
        LibreBlockSIT.setup()
        assertThrows(UnknownHostException::class.java) { InetAddress.getByName("example.com") }
        assertEquals(InetAddress.getByName("localhost").hostAddress, "127.0.0.1")
    }

    @Test
    fun `an SRV query fails at once`() {
        val query = Message.newQuery(Record.newRecord(Name.fromString("_minecraft._tcp.example.com."), Type.SRV, DClass.IN))
        LibreBlockSIT.setup()
        assertThrows(IOException::class.java) { Lookup.getDefaultResolver().send(query) }
    }
}
