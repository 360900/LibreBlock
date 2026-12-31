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

package org.libreblock.client.crash

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.client.ClientProcessChild
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.io.File
import java.nio.file.Files

@Test(groups = ["network"], singleThreaded = true)
class DisconnectReportTest {

    /** The program that lists the graphics cards does not answer: the disconnected screen and the report without the system's facts are there all the same. */
    private fun breakPacket(properties: Map<String, String> = emptyMap(), test: (home: File, first: String, report: String) -> Unit) {
        if (PlatformInfo.OS != OSTypes.LINUX) throw SkipException("The cards come from this program only on Linux")
        val home = Files.createTempDirectory("libreblock-broken-packet").toFile()
        try {
            val bin = File(home, "bin").apply { mkdir() }
            assertEquals(ProcessBuilder("mkfifo", "$home/never").start().waitFor(), 0)
            File(home, "cards").writeText("Class:\tVGA compatible controller [0300]\nVendor:\tTest vendor [1234]\nDevice:\tTest card [5678]\n\n")
            File(bin, "lspci").apply {
                writeText("#!/bin/sh\nif [ ! -e '$home/answered' ]; then\n\techo $$ >> '$home/lspci.pids'\n\tread line < '$home/never'\nfi\ncat '$home/cards'\n")
                setExecutable(true)
            }
            val (code, output) = ClientProcessChild.run("broken-packet", home.toPath(), properties, mapOf("PATH" to "$bin:${System.getenv("PATH")}"))
            assertEquals(code, 0, output)
            assertTrue("title: Lost connection to the server" in output, output)
            val first = File(home, "first.txt").readText()
            assertTrue("---- LibreBlock Network Protocol Error Report ----" in first, first)
            assertTrue("UnknownPacketIdException: packetId=0xc8, state=CONFIGURATION" in first, first)
            assertTrue("\n\tRender Distance: " in first, first)
            assertTrue(first.lines().last().startsWith("\tFile encoding: "), first)
            test(home, first, File(home, "debug").listFiles()!!.single().readText())
        } finally {
            ClientProcessChild.cardLists(home).forEach { it.destroyForcibly() }
            home.deleteRecursively()
        }
    }

    fun `the first report stays whole when the client ends before the cards are listed`() = breakPacket { home, first, report ->
        assertEquals(report, first)
        assertEquals(ClientProcessChild.cardLists(home).size, 2)
    }

    fun `the whole report has every entry in the same order as one filled at once`() = breakPacket(mapOf("libreblock.test.answer" to "true")) { home, first, report ->
        val client = first.indexOf("\n\tLaunched Version: ")
        assertTrue(report.startsWith(first.substring(0, client)), report)
        assertEquals(report.substring(report.indexOf("\n\tLaunched Version: ")).substringBeforeLast("\n\tCPU: "), first.substring(client))
        assertTrue("\n\tGraphics card #0 name: Test card\n" in report, report)
        val entries = report.substringAfter("-- System Details --\nDetails:\n").lines().filter { it.startsWith("\t") && !it.startsWith("\t\t") }.map { it.substring(1).substringBefore(": ") }
        assertEquals(entries, File(home, "entries.txt").readLines())
    }
}
