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
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    private fun config(allowCommands: Boolean = false) = ServerConfig(port = 25601, managementPort = 25602, player = "Player", creation = ServerConfig.Creation("My World", "42"), allowCommands = allowCommands, motd = "My World")

    @Test
    fun `an online account is the operator by its account id`() {
        val id = java.util.UUID.fromString("4566e69f-c907-48ee-8d71-d7ba5aa00d20")
        ServerFiles.operators(root, "Steve", true, id)
        assertEquals(listOf(OperatorEntry(id, "Steve", 4)), OperatorFile.read(Files.readString(root.resolve(ServerFiles.OPERATORS))))
        ServerFiles.operators(root, "Steve", false, id)
        assertEquals(emptyList(), OperatorFile.read(Files.readString(root.resolve(ServerFiles.OPERATORS))))
    }

    @Test
    fun `a save that was cut off counts for the next start`() {
        val file = root.resolve(ServerFiles.PROPERTIES)
        val unsaved = root.resolve("${ServerFiles.PROPERTIES}.unsaved")
        Files.writeString(file, "motd=old\n")
        Files.writeString(unsaved, "motd=new\n")
        val files = LaunchFiles.keep(root)
        Files.delete(file)
        files.restore()
        assertEquals("motd=new\n", Files.readString(file))

        Files.move(file, unsaved)
        ServerFiles.properties(root, mapOf("server-port" to "25601"))
        assertEquals("motd=new\nserver-port=25601\n", Files.readString(file))
        assertFalse(Files.exists(unsaved))
    }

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
        assertEquals("My World", values["level-name"])
        assertEquals("false", values["hardcore"])
        assertEquals("survival", values["gamemode"])
        assertEquals("normal", values["difficulty"])
        assertEquals("My World", values["motd"])
        assertFalse("enforce-whitelist" in values)
        assertEquals(listOf("--nogui", "--universe", ".", "--world", "world"), config.arguments())
        assertEquals(listOf("--nogui", "--universe", ".", "--world", "world", "--safeMode"), config.copy(safeMode = true).arguments())
        assertEquals(listOf("--nogui", "--universe", ".", "--world", "world", "--bonusChest"), config.copy(creation = config.creation!!.copy(bonusChest = true)).arguments())
        assertEquals(listOf("--nogui", "--universe", ".", "--world", "world"), config.copy(creation = null).arguments())
    }

    @Test
    fun `writes the save's game mode and difficulty and no creation keys for an existing world`() {
        val config = ServerConfig(port = 25601, managementPort = 25602, player = "Player", gameMode = "creative", difficulty = "hard")
        ServerFiles.properties(root, config.properties())

        val values = ServerFiles.read(root)
        assertEquals("creative", values["gamemode"])
        assertEquals("hard", values["difficulty"])
        assertFalse("level-name" in values || "level-seed" in values || "hardcore" in values)

        val unreadable = ServerConfig(port = 25601, managementPort = 25602, player = "Player", gameMode = null, difficulty = null).properties()
        assertFalse("gamemode" in unreadable || "difficulty" in unreadable)
        assertFailsWith<IllegalArgumentException> { ServerConfig(port = 25601, managementPort = 25602, player = "Player", difficulty = "Hard") }
    }

    /** Spec ui/world-create statements 80 and 81: what the server takes at first start. */
    @Test
    fun `writes the world creation keys`() {
        val creation = ServerConfig.Creation("Flat", "-7", true, "minecraft:flat", "{\"layers\":[]}", false, listOf("vanilla", "trade_rebalance"), listOf("minecart_improvements", "redstone_experiments"))
        ServerFiles.properties(root, ServerConfig(port = 25601, managementPort = 25602, player = "Player", gameMode = "spectator", difficulty = "peaceful", creation = creation).properties())

        val values = ServerFiles.read(root)
        assertEquals("-7", values["level-seed"])
        assertEquals("true", values["hardcore"])
        assertEquals("minecraft:flat", values["level-type"])
        assertEquals("{\"layers\":[]}", values["generator-settings"])
        assertEquals("false", values["generate-structures"])
        assertEquals("vanilla,trade_rebalance", values["initial-enabled-packs"])
        assertEquals("minecart_improvements,redstone_experiments", values["initial-disabled-packs"])
        assertEquals("spectator", values["gamemode"])
        assertEquals("peaceful", values["difficulty"])
    }

    @Test
    fun `writes normal difficulty for a new debug world`() {
        val debug = ServerConfig(port = 25601, managementPort = 25602, player = "Player", gameMode = "spectator", difficulty = "peaceful", creation = ServerConfig.Creation("Debug", levelType = "minecraft:debug_all_block_states"))
        assertEquals("normal", debug.properties()["difficulty"])
        assertEquals("peaceful", debug.copy(creation = null).properties()["difficulty"])
    }

    @Test
    fun `escapes a backslash in the new world's name`() {
        ServerFiles.properties(root, ServerConfig(port = 25601, managementPort = 25602, player = "Player", creation = ServerConfig.Creation("My\\World")).properties())

        assertTrue(Files.readString(root.resolve(ServerFiles.PROPERTIES)).contains("level-name=My\\\\World\n"))
        assertEquals("My\\World", ServerFiles.read(root)["level-name"])
    }

    @Test
    fun `reads properties that are not utf-8 as iso-8859-1`() {
        Files.write(root.resolve(ServerFiles.PROPERTIES), "motd=caf\u00e9\n".toByteArray(Charsets.ISO_8859_1))
        assertEquals("caf\u00e9", ServerFiles.read(root)["motd"])
        Files.write(root.resolve(ServerFiles.PROPERTIES), "motd=caf\u00e9\nmotd=later\n".toByteArray(Charsets.UTF_8))
        assertEquals("later", ServerFiles.read(root)["motd"])
    }

    @Test
    fun `merges properties that are not utf-8 as iso-8859-1`() {
        Files.write(root.resolve(ServerFiles.PROPERTIES), "motd=caf\u00e9\n".toByteArray(Charsets.ISO_8859_1))
        ServerFiles.properties(root, mapOf("server-port" to "25601"))
        val text = Files.readString(root.resolve(ServerFiles.PROPERTIES), Charsets.UTF_8)
        assertTrue(text.contains("motd=caf\u00e9") && text.contains("server-port=25601"))
    }

    @Test
    fun `checks the management secret like the server`() {
        assertTrue(ServerConfig.isSecret("abcdefghij0123456789abcdefghij0123456789"))
        assertFalse(ServerConfig.isSecret("abcdefghij0123456789abcdefghij012345678"))
        assertFalse(ServerConfig.isSecret("abcdefghij0123456789abcdefghij012345678-"))
        assertFalse(ServerConfig.isSecret("abcdefghij0123456789abcdefghij012345678\u00e9"))
        repeat(100) { assertTrue(ServerConfig.isSecret(ServerConfig.secret())) }
        assertFailsWith<IllegalArgumentException> { ServerConfig(port = 25601, managementPort = 25602, player = "Player", managementSecret = "a".repeat(39)) }
    }

    @Test
    fun `removes a leftover pumpkin configuration`() {
        Files.writeString(root.resolve(ServerFiles.LEFTOVERS), "[server]")

        ServerFiles.cleanup(root)
        ServerFiles.cleanup(root)

        assertFalse(Files.exists(root.resolve(ServerFiles.LEFTOVERS)))
    }

    @Test
    fun `hard-links the shared runtime tree into a world`() {
        val shared = root.resolve("runtime/libraries/org/example/1.0")
        Files.createDirectories(shared)
        val jar = Files.writeString(shared.resolve("example-1.0.jar"), "library")
        val world = root.resolve("world")

        ServerFiles.linkTree(root.resolve("runtime/libraries"), world.resolve("libraries"))
        ServerFiles.linkTree(root.resolve("runtime/libraries"), world.resolve("libraries"))
        ServerFiles.linkTree(root.resolve("runtime/missing"), world.resolve("missing"))

        val linked = world.resolve("libraries/org/example/1.0/example-1.0.jar")
        assertTrue(Files.isSameFile(jar, linked))
        assertFalse(Files.exists(world.resolve("missing")))
    }

    @Test
    fun `keeps the server's other keys and replaces its own`() {
        Files.writeString(
            root.resolve(ServerFiles.PROPERTIES),
            "#Server properties\nlevel-type=minecraft\\:normal\nserver-port=25565\nwhite-list=true\nmanagement-server-secret=old\npvp=false\n",
        )

        ServerFiles.properties(root, config().properties())
        val text = Files.readString(root.resolve(ServerFiles.PROPERTIES))
        val values = ServerFiles.read(root)

        assertTrue(text.startsWith("#Server properties\nlevel-type=minecraft\\:normal\nserver-port=25601\nwhite-list=false\n"), text)
        assertEquals("minecraft:normal", values["level-type"])
        assertEquals("false", values["pvp"])
        assertEquals("8", values["max-players"])
        assertNotEquals("old", values["management-server-secret"])
        assertEquals(1, text.lines().count { it.startsWith("server-port=") })
    }

    @Test
    fun `replaces duplicate keys with the client value`() {
        Files.writeString(
            root.resolve(ServerFiles.PROPERTIES),
            "server-port=25565\npvp=false\nserver-port=25566\nmotd=first\nmotd=second\n",
        )

        ServerFiles.properties(root, mapOf("server-port" to "25601"))
        val text = Files.readString(root.resolve(ServerFiles.PROPERTIES))
        val values = ServerFiles.read(root)

        assertEquals("25601", values["server-port"])
        assertEquals("false", values["pvp"])
        assertEquals("second", values["motd"])
        assertEquals(1, text.lines().count { it.startsWith("server-port=") })
    }

    @Test
    fun `keeps the values of keys it does not write`() {
        Files.writeString(root.resolve(ServerFiles.PROPERTIES), "enforce-whitelist=true\nwhite-list=true\n")

        ServerFiles.properties(root, config().properties())
        val values = ServerFiles.read(root)

        assertEquals("true", values["enforce-whitelist"])
        assertEquals("false", values["white-list"])
    }

    @Test
    fun `replaces and keeps values continued on the next line`() {
        Files.writeString(root.resolve(ServerFiles.PROPERTIES), "motd=a\\\n  b=c\nlevel\\-seed=x\\\\\nserver-port=1\\\n   continued\n# comment\\\npvp=false\n")

        ServerFiles.properties(root, mapOf("server-port" to "25601", "level-seed" to "42"))

        assertEquals(mapOf("motd" to "ab=c", "level-seed" to "42", "server-port" to "25601", "pvp" to "false"), ServerFiles.read(root))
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
    fun `keeps the server's reading of other entries when writing operators`() {
        Files.writeString(root.resolve(ServerFiles.OPERATORS), """[{"uuid":"00000000-0000-3000-8000-000000000001","name":"Friend","level":9},{"name":"Nobody"},5,{"uuid":"00000000-0000-3000-8000-000000000002","name":"Lost"}]""")

        ServerFiles.operators(root, "Player", true)

        val ops = OperatorFile.read(Files.readString(root.resolve(ServerFiles.OPERATORS)))
        assertEquals(listOf("Friend" to 4, "Player" to 4), ops.map { it.name to it.level })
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

    @Test
    fun `a class path jar with the runtime's content keeps the runtime's time`() {
        val source = Files.writeString(root.resolve("asm.jar"), "asm")
        val target = Files.writeString(Files.createDirectories(root.resolve("libraries")).resolve("asm.jar"), "asm")
        Files.setLastModifiedTime(source, FileTime.fromMillis(1_700_000_000_000))

        ServerFiles.link(source, target)
        ServerFiles.time(source, target)

        assertEquals(Files.getLastModifiedTime(source), Files.getLastModifiedTime(target))
    }

    @Test
    fun `an operator list that can not be read completely is kept`() {
        val file = root.resolve(ServerFiles.OPERATORS)
        val friend = """{"uuid":"00000000-0000-3000-8000-000000000001","name":"Friend","level":2,"bypassesPlayerLimit":true}"""
        for ((index, damaged) in listOf("[$friend,", "[$friend,5,$friend]", "{}").withIndex()) {
            Files.writeString(file, damaged)
            ServerFiles.operators(root, "Player", true)
            assertEquals(damaged, Files.readString(root.resolve("ops.json.corrupt${if (index == 0) "" else ".$index"}")))
        }
        Files.writeString(file, "[$friend]")
        ServerFiles.operators(root, "Player", true)
        assertFalse(Files.exists(root.resolve("ops.json.corrupt.3")))
    }

    @Test
    fun `a damaged ban list is kept and its bans before the damage stay`() {
        val ban = """{"ip":"10.0.0.5","reason":"r"}"""
        for (name in listOf("banned-players.json", "banned-ips.json")) {
            val file = root.resolve(name)
            for ((index, damaged) in listOf("[$ban,{\"ip\":", "[$ban,5]", "[$ban]]", "[$ban]\n{\"ip\":1}", "{}", "\u0000\u0000").withIndex()) {
                Files.writeString(file, damaged)
                ServerFiles.bans(root)
                assertEquals(if (index < 4) listOf(Jackson.MAPPER.readTree(ban)) else emptyList(), Jackson.MAPPER.readTree(Files.readString(file)).toList())
                assertEquals(damaged, Files.readString(root.resolve("$name.corrupt${if (index == 0) "" else ".$index"}")))
            }
            for (valid in listOf("", "[]", "[$ban]\n", "[{}]")) {
                Files.writeString(file, valid)
                ServerFiles.bans(root)
                assertEquals(valid, Files.readString(file))
            }
        }
    }

    @Test
    fun `a damaged ban list that can not be kept stops the start`() {
        val file = Files.writeString(root.resolve("banned-ips.json"), "[")
        root.toFile().setWritable(false)
        try {
            assertFailsWith<IOException> { ServerFiles.bans(root) }
        } finally {
            root.toFile().setWritable(true)
        }
        assertEquals("[", Files.readString(file))
    }

    @Test
    fun `a ban list that can not be read stops the start`() {
        for (name in listOf("banned-players.json", "banned-ips.json")) {
            val file = Files.writeString(root.resolve(name), "[]")
            file.toFile().setReadable(false)
            try {
                assertTrue(name in assertFailsWith<IOException> { ServerFiles.bans(root) }.message!!)
            } finally {
                file.toFile().setReadable(true)
            }
            assertEquals("[]", Files.readString(file))
        }
    }

    @Test
    fun `a rewritten file has the permissions of the old one`() {
        val file = root.resolve(ServerFiles.OPERATORS)
        Files.writeString(file, "[]")
        val closed = PosixFilePermissions.fromString("rw-------")
        Files.setPosixFilePermissions(file, closed)
        ServerFiles.operators(root, "Player", true)
        assertEquals(closed, Files.getPosixFilePermissions(file))
    }

    @Test
    fun `damaged properties are kept and never stop the start`() {
        val file = root.resolve(ServerFiles.PROPERTIES)
        val text = "motd=mine\nlevel-type=\\uZZZZ\n\\uQQ=1\nview-distance=8\n\u0000\u0000\u0000"
        Files.writeString(file, text)
        assertEquals(mapOf("motd" to "mine", "view-distance" to "8"), ServerFiles.read(root))
        ServerFiles.properties(root, mapOf("view-distance" to "9"))
        assertEquals(mapOf("motd" to "mine", "view-distance" to "9"), ServerFiles.read(root))
        assertEquals(text, Files.readString(root.resolve("${ServerFiles.PROPERTIES}.corrupt")))
    }

    @Test
    fun `a damaged list of managed mods never stops the start`() {
        val folder = Files.createDirectories(root.resolve(ServerFiles.MODS))
        for (damaged in listOf(ByteArray(12), "old.jar\n".toByteArray() + 0xFF.toByte(), "[".repeat(5000).toByteArray(), "..\nold.jar".toByteArray())) {
            Files.write(folder.resolve("old.jar"), byteArrayOf(1))
            Files.write(folder.resolve(ServerFiles.MANAGED_MODS), damaged)
            ServerFiles.mods(root, emptyList())
            assertEquals("\n", Files.readString(folder.resolve(ServerFiles.MANAGED_MODS)))
        }
        assertFalse(Files.exists(folder.resolve("old.jar")))
    }
}
