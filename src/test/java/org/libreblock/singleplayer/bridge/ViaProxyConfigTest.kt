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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ViaProxyConfigTest {
    @Test
    fun `renders a complete loopback config`() {
        val config = ViaProxyConfig(bindPort = 25568, targetPort = 25566, targetVersion = "26.3")

        assertEquals(EXPECTED, config.render())

        val values = parse(config.render())
        assertEquals("127.0.0.1:25568", values.getValue("bind-address"))
        assertEquals("127.0.0.1:25566", values.getValue("target-address"))
        assertEquals("26.3", values.getValue("target-version"))
        assertEquals("false", values.getValue("proxy-online-mode"))
        assertEquals("NONE", values.getValue("auth-method"))
        assertEquals("8000", values.getValue("connect-timeout"))
        assertEquals("false", values.getValue("log-ips"))
        assertTrue(values.getValue("bind-address").startsWith("127.0.0.1:"))
        assertTrue(values.getValue("target-address").startsWith("127.0.0.1:"))
    }

    @Test
    fun `emits all offline CLI flags`() {
        val config = ViaProxyConfig(bindPort = 25568, targetPort = 25566, targetVersion = "26.3", connectTimeout = 1500)
        val arguments = config.arguments()

        assertEquals("cli", arguments.first())
        assertTrue(arguments.containsAll(listOf("--bind-address", "127.0.0.1:25568")))
        assertTrue(arguments.containsAll(listOf("--target-address", "127.0.0.1:25566")))
        assertTrue(arguments.containsAll(listOf("--target-version", "26.3")))
        assertTrue(arguments.containsAll(listOf("--proxy-online-mode", "false")))
        assertTrue(arguments.containsAll(listOf("--auth-method", "NONE")))
        assertTrue(arguments.containsAll(listOf("--connect-timeout", "1500")))

        val command = config.command(Path.of("/java"), Path.of("/ViaProxy.jar"))
        assertEquals(listOf("/java", "-DskipUpdateCheck", "-jar", "/ViaProxy.jar"), command.take(4))
        assertEquals(arguments, command.drop(4))
    }

    @Test
    fun `writes the full file into the bridge directory`() {
        val root = Files.createTempDirectory("libreblock-viaproxy-config")
        try {
            val config = ViaProxyConfig(bindPort = 25568, targetPort = 25566, targetVersion = "26.3")
            val file = config.write(root)

            assertEquals(ViaProxyConfig.FILE, file.fileName.toString())
            assertEquals(config.render(), Files.readString(file))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `rejects invalid values`() {
        assertThrows<IllegalArgumentException> { ViaProxyConfig(bindPort = 0, targetPort = 25566, targetVersion = "26.3") }
        assertThrows<IllegalArgumentException> { ViaProxyConfig(bindPort = 25568, targetPort = 0, targetVersion = "26.3") }
        assertThrows<IllegalArgumentException> { ViaProxyConfig(bindPort = 25568, targetPort = 25566, targetVersion = " ") }
        assertThrows<IllegalArgumentException> { ViaProxyConfig(bindPort = 25568, targetPort = 25566, targetVersion = "26.3", connectTimeout = 0) }
    }

    private fun parse(text: String): Map<String, String> {
        return text.lineSequence()
            .filter { it.isNotBlank() }
            .associate { line ->
                val index = line.indexOf(':')
                require(index > 0) { "Invalid YAML line: $line" }
                line.substring(0, index).trim() to unquote(line.substring(index + 1).trim())
            }
    }

    private fun unquote(value: String): String {
        if (value.length < 2 || value.first() != '"' || value.last() != '"') return value
        return value.substring(1, value.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
    }

    companion object {
        private val EXPECTED = """
            bind-address: "127.0.0.1:25568"
            target-address: "127.0.0.1:25566"
            target-version: "26.3"
            connect-timeout: 8000
            compression-threshold: 256
            proxy-online-mode: false
            auth-method: NONE
            log-ips: false
        """.trimIndent() + "\n"
    }
}
