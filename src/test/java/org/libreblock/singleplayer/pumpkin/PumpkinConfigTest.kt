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

package org.libreblock.singleplayer.pumpkin

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PumpkinConfigTest {
    @Test
    fun `renders a complete loopback config`() {
        val config = PumpkinConfig(port = 25566, seed = "123")

        assertEquals(EXPECTED, config.render())

        val values = parse(config.render())
        assertEquals("127.0.0.1:25566", string(values, "networking.java.address"))
        assertEquals(false, boolean(values, "networking.java.online_mode"))
        assertEquals(false, boolean(values, "networking.java.authentication.enabled"))
        assertEquals(false, boolean(values, "networking.java.encryption"))
        assertEquals(false, boolean(values, "networking.bedrock.enabled"))
        assertEquals(false, boolean(values, "networking.lan_broadcast.enabled"))
        assertEquals(false, boolean(values, "telemetry.enabled"))
        assertEquals(false, boolean(values, "update_checker.enabled"))
        assertEquals(false, boolean(values, "plugins.enabled"))
        assertEquals(false, boolean(values, "logging.color"))
        assertEquals(8, integer(values, "networking.java.view_distance"))
        assertEquals(8, integer(values, "networking.java.simulation_distance"))
        assertEquals("anvil", string(values, "world.chunk.type"))
        assertFalse(config.render().contains("0.0.0.0"))
    }

    @Test
    fun `escapes strings`() {
        val config = PumpkinConfig(
            port = 1234,
            seed = "a\"b\\c",
            motd = "line1\nline2\ttab",
        )

        val values = parse(config.render())

        assertEquals("a\"b\\c", string(values, "seed"))
        assertEquals("line1\nline2\ttab", string(values, "networking.java.motd"))
        assertEquals("127.0.0.1:1234", string(values, "networking.java.address"))
    }

    @Test
    fun `grants command permissions when enabled`() {
        val values = parse(PumpkinConfig(port = 25566, allowCommands = true).render())

        assertEquals(2, integer(values, "commands.default_op_level"))
        assertFalse(parse(PumpkinConfig(port = 25566).render()).containsKey("commands.default_op_level"))
    }

    @Test
    fun `writes the full file into the working directory`() {
        val root = Files.createTempDirectory("libreblock-pumpkin-config")
        try {
            val config = PumpkinConfig(port = 25566, viewDistance = 12, simulationDistance = 6)
            val file = config.write(root)

            assertEquals(PumpkinConfig.FILE, file.fileName.toString())
            assertEquals(config.render(), Files.readString(file))
            assertEquals(12, integer(parse(Files.readString(file)), "networking.java.view_distance"))
            assertEquals(6, integer(parse(Files.readString(file)), "networking.java.simulation_distance"))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `rejects invalid values`() {
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 0) }
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 65536) }
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 25566, viewDistance = 1) }
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 25566, simulationDistance = 65) }
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 25566, chunkFormat = "region") }
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 25566, gameMode = "Survivalist") }
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 25566, difficulty = "Impossible") }
        assertThrows<IllegalArgumentException> { PumpkinConfig(port = 25566, logLevel = "loud") }
    }

    private fun parse(text: String): Map<String, String> {
        val values = mutableMapOf<String, String>()
        var section = ""
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1)
                continue
            }
            val index = line.indexOf('=')
            require(index > 0) { "Invalid TOML line: $line" }
            val key = line.substring(0, index).trim()
            values[if (section.isEmpty()) key else "$section.$key"] = line.substring(index + 1).trim()
        }
        return values
    }

    private fun string(values: Map<String, String>, key: String): String = unquote(values.getValue(key))
    private fun boolean(values: Map<String, String>, key: String): Boolean = values.getValue(key).toBoolean()
    private fun integer(values: Map<String, String>, key: String): Int = values.getValue(key).toInt()

    private fun unquote(value: String): String {
        if (value.length < 2 || value.first() != '"' || value.last() != '"') return value
        val body = value.substring(1, value.length - 1)
        val result = StringBuilder()
        var index = 0
        while (index < body.length) {
            val char = body[index++]
            if (char != '\\') {
                result.append(char)
                continue
            }
            when (val escaped = body[index++]) {
                '\\' -> result.append('\\')
                '"' -> result.append('"')
                'n' -> result.append('\n')
                'r' -> result.append('\r')
                't' -> result.append('\t')
                'u' -> {
                    result.append(body.substring(index, index + 4).toInt(16).toChar())
                    index += 4
                }

                else -> throw IllegalArgumentException("Invalid escape: $escaped")
            }
        }
        return result.toString()
    }

    companion object {
        private val EXPECTED = """
            seed = "123"
            default_difficulty = "Normal"
            default_gamemode = "Survival"
            hardcore = false
            force_gamemode = false
            allow_nether = true
            allow_end = true
            default_level_name = "world"
            spawn_protection = 16

            [logging]
            enabled = true
            level = "info"
            color = false
            timestamp = true
            file = "latest.log"

            [world]
            autosave_ticks = 6000

            [world.chunk]
            type = "anvil"

            [networking.java]
            enabled = true
            address = "127.0.0.1:25566"
            online_mode = false
            encryption = false
            max_players = 1
            view_distance = 8
            simulation_distance = 8
            motd = "LibreBlock local world"

            [networking.java.authentication]
            enabled = false

            [networking.bedrock]
            enabled = false

            [networking.query]
            enabled = false

            [networking.management]
            enabled = false

            [networking.proxy]
            enabled = false

            [networking.lan_broadcast]
            enabled = false

            [plugins]
            enabled = false

            [update_checker]
            enabled = false

            [telemetry]
            enabled = false
        """.trimIndent() + "\n"
    }
}
