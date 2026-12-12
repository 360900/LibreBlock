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

package org.libreblock.singleplayer.server

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ServerFilesTest {
    private lateinit var root: Path

    @BeforeEach
    fun setup() {
        root = Files.createTempDirectory("libreblock-server-files")
    }

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun config(allowCommands: Boolean = false) = ServerConfig(port = 25601, managementPort = 25602, player = "Player", seed = "42", allowCommands = allowCommands, motd = "My World")

    @Test
    fun `writes the server properties`() {
        val config = config()
        ServerFiles.properties(root, config.properties())

        val values = ServerFiles.read(root)
        assertEquals("127.0.0.1", values["server-ip"])
        assertEquals("25601", values["server-port"])
        assertEquals("false", values["online-mode"])
        assertEquals("false", values["enforce-secure-profile"])
        assertEquals("false", values["white-list"])
        assertEquals("0", values["spawn-protection"])
        assertEquals("true", values["management-server-enabled"])
        assertEquals("127.0.0.1", values["management-server-host"])
        assertEquals("25602", values["management-server-port"])
        assertEquals(config.managementSecret, values["management-server-secret"])
        assertEquals("false", values["management-server-tls-enabled"])
        assertEquals("42", values["level-seed"])
        assertEquals("survival", values["gamemode"])
        assertEquals("normal", values["difficulty"])
        assertEquals("My World", values["motd"])
    }

    @Test
    fun `keeps the server's other keys and replaces its own`() {
        Files.writeString(
            root.resolve(ServerFiles.PROPERTIES),
            "#Server properties\nlevel-type=minecraft\\:normal\nserver-port=25565\nwhite-list=true\nmanagement-server-secret=old\nmax-players=20\n",
        )

        ServerFiles.properties(root, config().properties())
        val text = Files.readString(root.resolve(ServerFiles.PROPERTIES))
        val values = ServerFiles.read(root)

        assertTrue(text.startsWith("#Server properties\nlevel-type=minecraft\\:normal\nserver-port=25601\nwhite-list=false\n"), text)
        assertEquals("minecraft:normal", values["level-type"])
        assertEquals("20", values["max-players"])
        assertNotEquals("old", values["management-server-secret"])
        assertEquals(1, text.lines().count { it.startsWith("server-port=") })
    }

    @Test
    fun `escapes values like java properties`() {
        ServerFiles.properties(root, mapOf("motd" to " Ünïcode = world: #1\n", "level-seed" to "back\\slash"))

        assertEquals(" Ünïcode = world: #1\n", ServerFiles.read(root)["motd"])
        assertEquals("back\\slash", ServerFiles.read(root)["level-seed"])
        assertTrue(Files.readString(root.resolve(ServerFiles.PROPERTIES)).all { it.code < 0x80 })
    }

    @Test
    fun `starts each world with a fresh management secret`() {
        val first = config().managementSecret
        val second = config().managementSecret

        assertNotEquals(first, second)
        assertEquals(40, first.length)
        assertTrue(first.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' })
    }

    @Test
    fun `makes the local player operator when the world allows commands`() {
        ServerFiles.operators(root, "Player", true)

        val ops = Jackson.MAPPER.readTree(root.resolve(ServerFiles.OPERATORS).toFile())
        assertEquals(1, ops.size())
        assertEquals("a01e3843-e521-3998-958a-f459800e4d11", ops[0]["uuid"].asText())
        assertEquals("Player", ops[0]["name"].asText())
        assertEquals(4, ops[0]["level"].asInt())
        assertEquals(false, ops[0]["bypassesPlayerLimit"].asBoolean())
    }

    @Test
    fun `removes the local player but keeps other operators`() {
        Files.writeString(
            root.resolve(ServerFiles.OPERATORS),
            """[{"uuid":"a01e3843-e521-3998-958a-f459800e4d11","name":"Player","level":4,"bypassesPlayerLimit":false},{"uuid":"00000000-0000-3000-8000-000000000001","name":"Friend","level":2,"bypassesPlayerLimit":true}]""",
        )

        ServerFiles.operators(root, "Player", false)

        val ops = Jackson.MAPPER.readTree(root.resolve(ServerFiles.OPERATORS).toFile())
        assertEquals(1, ops.size())
        assertEquals("Friend", ops[0]["name"].asText())
        assertEquals(2, ops[0]["level"].asInt())

        ServerFiles.operators(root, "Player", true)
        assertEquals(2, Jackson.MAPPER.readTree(root.resolve(ServerFiles.OPERATORS).toFile()).size())
    }

    @Test
    fun `writes an empty operator list without commands`() {
        ServerFiles.operators(root, "Player", false)

        assertEquals(0, Jackson.MAPPER.readTree(root.resolve(ServerFiles.OPERATORS).toFile()).size())
    }

    @Test
    fun `accepts the eula only in the world folder`() {
        ServerFiles.eula(root)

        assertEquals("eula=true\n", Files.readString(root.resolve(ServerFiles.EULA)))
    }

    @Test
    fun `links managed mods and keeps the player's own`() {
        val runtimes = Files.createDirectories(root.resolve("runtimes"))
        val lithium = Files.write(runtimes.resolve("lithium.jar"), "lithium".encodeToByteArray())
        val ferrite = Files.write(runtimes.resolve("ferritecore.jar"), "ferrite".encodeToByteArray())
        val world = root.resolve("world")
        Files.createDirectories(world.resolve(ServerFiles.MODS))
        Files.writeString(world.resolve(ServerFiles.MODS).resolve("own.jar"), "own")

        ServerFiles.mods(world, listOf(lithium, ferrite))
        assertContentEquals("lithium".encodeToByteArray(), Files.readAllBytes(world.resolve("mods/lithium.jar")))
        assertContentEquals("ferrite".encodeToByteArray(), Files.readAllBytes(world.resolve("mods/ferritecore.jar")))

        ServerFiles.mods(world, listOf(lithium))
        assertTrue(Files.exists(world.resolve("mods/lithium.jar")))
        assertFalse(Files.exists(world.resolve("mods/ferritecore.jar")))
        assertTrue(Files.exists(world.resolve("mods/own.jar")))
        assertEquals("lithium.jar\n", Files.readString(world.resolve("mods").resolve(ServerFiles.MANAGED_MODS)))
    }

    @Test
    fun `replaces a changed link target`() {
        val source = Files.writeString(root.resolve("server.jar"), "new")
        val target = root.resolve(".fabric/server/26.4-server.jar")
        Files.createDirectories(target.parent)
        Files.writeString(target, "old")

        ServerFiles.link(source, target)
        ServerFiles.link(source, target)

        assertEquals("new", Files.readString(target))
        assertFalse(Files.exists(target.resolveSibling("26.4-server.jar.part")))
    }
}
