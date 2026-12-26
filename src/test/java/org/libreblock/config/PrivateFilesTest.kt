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
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.chat.ChatHistory
import org.libreblock.gui.rendering.profiling.ProfilingCapture
import org.libreblock.singleplayer.CrashHandler
import org.libreblock.singleplayer.process.LogTail
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.util.crash.CrashReportUtil
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

/** What holds something private is for its owner only, from its creation on and when an earlier version left it open. */
class PrivateFilesTest {
    @TempDir
    lateinit var root: Path

    @BeforeEach
    fun posix() = assumeTrue("posix" in root.fileSystem.supportedFileAttributeViews())

    private var Path.rights: String
        get() = PosixFilePermissions.toString(Files.getPosixFilePermissions(this))
        set(value) {
            Files.setPosixFilePermissions(this, PosixFilePermissions.fromString(value))
        }

    private fun folder(name: String, rights: String = "rwxr-xr-x") = Files.createDirectories(root.resolve(name)).also { it.rights = rights }
    private fun file(name: String, content: String = "a") = root.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, content).rights = "rw-r--r--" }

    private fun properties(world: Path) = ServerFiles.properties(world, ServerConfig(port = 25601, managementPort = 25602, player = "Player").properties())

    @Test
    fun `the management secret of a hosted world`() {
        val world = folder("world")
        properties(world)
        val file = world.resolve(ServerFiles.PROPERTIES)
        assertEquals("rw-------", file.rights)
        file.rights = "rw-r--r--"
        properties(world)
        assertEquals("rw-------", file.rights)

        Files.writeString(file, "a=\\uZZZZ")
        file.rights = "rw-r--r--"
        properties(world)
        assertEquals("rw-------", world.resolve("server.properties.corrupt").rights)
    }

    @Test
    fun `logs of a hosted world, with those the server writes`() {
        LogTail("server", root.resolve("logs/server.log")).use { it.append("<Player> hello") }
        assertEquals("rwx------", root.resolve("logs").rights)
        assertEquals("rw-------", root.resolve("logs/server.log").rights)

        root.resolve("logs").rights = "rwxr-xr-x"
        root.resolve("logs/server.log").rights = "rw-r--r--"
        LogTail("server", root.resolve("logs/server.log")).close()
        assertEquals("rwx------", root.resolve("logs").rights)
        assertEquals("rw-------", root.resolve("logs/server.log").rights)
    }

    @Test
    fun `reports`() {
        val crash = CrashHandler().capture(root, UUID(0L, 0L), "server", 1, 1.seconds, null, listOf("line")).logFile
        val client = CrashReportUtil.save("details", root.resolve("crash-reports").toFile())!!.toPath()
        val report = KeptFiles.report(folder("debug"), "disconnect")
        for (file in listOf(crash, client, report)) {
            assertEquals("rw-------", file.rights)
            assertEquals("rwx------", file.parent.rights)
        }
        assertEquals("details", Files.readString(client))
    }

    @Test
    fun `the command history`() {
        val file = root.resolve("command_history.txt")
        ChatHistory.Commands(file).add("/login secret")
        assertEquals("rw-------", file.rights)
        file.rights = "rw-r--r--"
        ChatHistory.Commands(file)
        assertEquals("rw-------", file.rights)
    }

    @Test
    fun `a world that several users share stays open to them`() {
        val world = folder("world", "rwxrwxr-x")
        Files.setAttribute(world, "unix:mode", 0b010_111_111_101) // hands on its group
        val file = file("world/server.properties")
        file.rights = "rw-rw-r--"
        val plain = Files.createDirectory(world.resolve("plain")).rights // the umask of whoever runs this
        properties(world)
        assertEquals("rw-rw-r--", file.rights)
        LogTail("server", world.resolve("logs/server.log")).close()
        assertEquals(plain, world.resolve("logs").rights)
        PrivateFiles.close(root, root)
        assertEquals("rw-rw-r--", file.rights)
        assertEquals("rwxrwxr-x", world.rights)
    }

    @Test
    fun `everybody's folder is left alone, and what is written there is not for everybody`() {
        val folder = folder("everybody", "rwxrwxrwx")
        Files.setAttribute(folder, "unix:mode", 0b001_111_111_111) // as /tmp
        assertFalse(KeptFiles.shared(folder))
        KeptFiles.close(folder)
        assertEquals("rwxrwxrwx", folder.rights)
        assertEquals("rw-------", KeptFiles.report(folder, "report").rights)
    }

    @Test
    fun `what earlier versions left open is closed at the start`() {
        val closed = listOf("command_history.txt", "command_history.txt.corrupt", "downloads/log.json", "worlds/a/server.properties", "worlds/a/server.properties.corrupt").map { file(it) }
        val folders = listOf("crash-reports", "debug", "dumps", "logs", "worlds/a/logs", "worlds/a/crash", "worlds/a/crash-reports").map { folder(it) }
        val open = listOf("options.txt", "worlds/a/ops.json", "worlds/a/world/level.dat").map { file(it) }
        PrivateFiles.close(root, root.resolve("worlds"))
        PrivateFiles.close(root.resolve("missing"), root.resolve("none"))
        for (file in closed) assertEquals("rw-------", file.rights, "$file")
        for (folder in folders) assertEquals("rwx------", folder.rights, "$folder")
        for (file in open) assertEquals("rw-r--r--", file.rights, "$file")
        assertEquals("rwxr-xr-x", root.resolve("worlds/a/world").also { it.rights = "rwxr-xr-x"; PrivateFiles.close(root, root.resolve("worlds")) }.rights)
    }

    @Test
    fun `an unfinished newer save is finished before its file is closed`() {
        val now = Instant.now()
        for (name in listOf("command_history.txt", "worlds/a/server.properties")) {
            val file = file(name, "old\n")
            Files.setLastModifiedTime(file, FileTime.from(now))
            Files.writeString(root.resolve("$name.unsaved"), "new\n") // the client ended before it was at its place
        }
        Thread.sleep(20) // the clock of the file system is coarser
        PrivateFiles.close(root, root.resolve("worlds"))
        for (name in listOf("command_history.txt", "worlds/a/server.properties")) {
            assertEquals("new\n", Files.readString(KeptFiles.readable(root.resolve(name))), name)
            assertEquals("rw-------", root.resolve(name).rights)
            assertFalse(Files.exists(root.resolve("$name.unsaved")))
        }
        assertEquals(listOf("new"), ChatHistory.Commands(root.resolve("command_history.txt")).entries)
    }

    @Test
    fun `an unfinished save that can not be finished is not given up`() {
        val file = file("command_history.txt", "old\n")
        file.rights = "r--r--r--"
        assumeFalse(Files.isWritable(file)) // root
        Files.writeString(root.resolve("command_history.txt.unsaved"), "new\n")
        Thread.sleep(20)
        repeat(2) { PrivateFiles.close(root, root.resolve("worlds")) }
        assertEquals("new\n", Files.readString(KeptFiles.readable(file)))
    }

    @Test
    fun `what is linked or in a shared folder is left alone`() {
        val elsewhere = folder("elsewhere")
        val shared = listOf("elsewhere/history", "elsewhere/properties", "elsewhere/world/server.properties").map { file(it) }
        val home = folder("home")
        Files.createSymbolicLink(home.resolve("command_history.txt"), elsewhere.resolve("history"))
        Files.createSymbolicLink(home.resolve("logs"), elsewhere)
        Files.createSymbolicLink(folder("home/worlds/a").resolve("server.properties"), elsewhere.resolve("properties"))
        Files.createSymbolicLink(home.resolve("worlds/b"), elsewhere.resolve("world"))
        PrivateFiles.close(home, home.resolve("worlds"))
        for (file in shared) assertEquals("rw-r--r--", file.rights, "$file")
        assertEquals("rwxr-xr-x", elsewhere.rights)

        val open = folder("open", "rwxrwxr-x")
        Files.setAttribute(open, "unix:mode", 0b010_111_111_101)
        val history = file("open/command_history.txt")
        PrivateFiles.close(open, open.resolve("worlds"))
        ChatHistory.Commands(history).add("/help")
        assertEquals("rw-r--r--", history.rights)
    }

    @Test
    fun `a copy of a file is closed from its creation on`() {
        val file = file("a")
        val rights = ArrayList<String>()
        KeptFiles.disk = object : KeptFiles.Disk() {
            override fun write(file: Path, channel: FileChannel, buffer: ByteBuffer, position: Long) {
                rights += file.rights
                super.write(file, channel, buffer, position)
            }
        }
        try {
            KeptFiles.copy(file, ".corrupt", private = true)
        } finally {
            KeptFiles.disk = KeptFiles.Disk()
        }
        assertEquals(listOf("rw-------"), rights)
    }

    @Test
    fun `a file whose rights can not be changed is written`() {
        val device = Path.of("/dev/null") // of root
        assumeFalse(Files.getOwner(root) == Files.getOwner(device))
        val rights = device.rights
        KeptFiles.privateStream(device, append = true).use { it.write(1) }
        assertEquals(rights, device.rights)
    }

    @Test
    fun `the quick play log and the profiling archive`() {
        val log = file("quick play/log.json")
        QuickPlayLog.world = QuickPlayLog.WorldData(QuickPlayLog.Type.MULTIPLAYER, "example.org", "a")
        try {
            QuickPlayLog.login({ Gamemodes.SURVIVAL }, log)!!.get(10, TimeUnit.SECONDS)
        } finally {
            QuickPlayLog.world = null
        }
        assertTrue("example.org" in Files.readString(log))
        assertEquals("rw-------", log.rights)

        val archive = ProfilingCapture.write(root.resolve("debug/profiling"), { "a.zip" }, listOf("a.txt" to byteArrayOf(1))).toPath()
        assertEquals("rw-------", archive.rights)
        assertEquals("rwx------", archive.parent.rights)
    }

    @Test
    fun `java finds a closed folder for its own crash file`() {
        PrivateFiles.close(root.resolve("home"), root.resolve("home/worlds"))
        assertEquals("rwx------", root.resolve("home/crash-reports").rights)
    }

    @Test
    fun `a shared world keeps its rights with a narrow umask`() {
        val world = folder("world", "rwxrwxr-x")
        Files.setAttribute(world, "unix:mode", 0b010_111_111_101)
        val file = file("world/server.properties").also { it.rights = "rw-rw-r--" }
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val process = ProcessBuilder("sh", "-c", "umask 077; exec \"\$@\"", "sh", java, "-cp", System.getProperty("java.class.path"), PrivateFilesChild::class.java.name, root.toString(), world.toString()).redirectErrorStream(true).redirectOutput(root.resolve("child.log").toFile()).start()
        val ended = process.waitFor(60, TimeUnit.SECONDS)
        if (!ended) process.destroyForcibly().waitFor()
        assertTrue(ended && process.exitValue() == 0, Files.readString(root.resolve("child.log")))
        assertEquals("rw-rw-r--", file.rights)
        assertTrue("motd=" in Files.readString(file))
        assertEquals("rwxrwxr-x", world.rights)
    }
}

/** Writes the settings of a world like a client that is started with another umask. */
internal object PrivateFilesChild {
    @JvmStatic
    fun main(args: Array<String>) {
        var status = 1
        try {
            val (home, world) = args.map { Path.of(it) }
            ServerFiles.properties(world, ServerConfig(port = 25601, managementPort = 25602, player = "Player").properties())
            PrivateFiles.close(home, home)
            status = 0
        } catch (error: Throwable) {
            error.printStackTrace()
        } finally {
            Runtime.getRuntime().halt(status)
        }
    }
}
