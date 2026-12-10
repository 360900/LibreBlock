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

package org.libreblock.singleplayer.bridge

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.singleplayer.PortAllocator
import org.libreblock.singleplayer.process.FakeStatusServer
import org.libreblock.singleplayer.process.ProcessState
import org.libreblock.singleplayer.process.StatusProbe
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path

@Test(groups = ["singleplayer"])
class ViaProxyServerTest {
    private fun java(): Path = Path.of(System.getProperty("java.home"), "bin", if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java")

    private fun command(port: Int, motd: String, vararg options: String): List<String> {
        return listOf(
            java().toString(), "-cp", System.getProperty("java.class.path"),
            FakeStatusServer::class.java.name, port.toString(), "777", motd, *options,
        )
    }

    fun `waits for a translated status ping and stops cleanly`() {
        val root = Files.createTempDirectory("libreblock-viaproxy")
        val ports = PortAllocator.allocatePair()
        val config = ViaProxyConfig(bindPort = ports.proxy, targetPort = ports.pumpkin, targetVersion = "26.3")
        val server = ViaProxyServer(root, config, command(ports.proxy, "Fake world", "--echo"))
        try {
            val status = server.start()

            assertEquals(778, status.protocol)
            assertEquals("Fake world", status.motd)
            assertEquals(ports.proxy, server.port)
            assertTrue(Files.isDirectory(root))
            assertTrue(server.logTail.any { it.contains("Started server") })

            server.stop()

            assertEquals(ProcessState.STOPPED, server.state)
            assertEquals(0, server.exitCode)
            assertTrue(server.logTail.any { it.contains("Stopping server") })
        } finally {
            server.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `reports the unsupported protocol message`() {
        val root = Files.createTempDirectory("libreblock-viaproxy")
        val port = PortAllocator.allocate()
        val config = ViaProxyConfig(bindPort = port, targetPort = PortAllocator.allocate(), targetVersion = "26.3")
        val server = ViaProxyServer(root, config, command(port, "Fake world", "--echo", "--unsupported-above=777"))
        try {
            server.start()

            val status = StatusProbe.ping(port, 778)

            assertEquals(-1, status.protocol)
            assertTrue(status.motd!!.contains("Your client version is not supported by ViaProxy!"))
            assertTrue(status.json.contains("not supported"))
        } finally {
            server.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `builds the command from the current JVM`() {
        val jar = Path.of("ViaProxy-3.4.14.jar")
        val config = ViaProxyConfig(bindPort = 25568, targetPort = 25566, targetVersion = "26.3")

        val command = ViaProxyServer.command(jar, config)

        assertEquals(ViaProxyServer.currentJava().toString(), command.first())
        assertEquals(listOf("-DskipUpdateCheck", "-jar", jar.toString()), command.subList(1, 4))
        assertTrue(command.contains("--bind-address"))
        assertTrue(command.contains("127.0.0.1:25568"))
        assertTrue(command.contains("--target-version"))
        assertTrue(command.contains("26.3"))
        assertTrue(command.contains("NONE"))
    }
}
