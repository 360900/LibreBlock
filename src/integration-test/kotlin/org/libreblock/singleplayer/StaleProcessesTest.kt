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

package org.libreblock.singleplayer

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.singleplayer.process.FakeManagement
import org.libreblock.singleplayer.process.ProcessTestChild
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Test(groups = ["singleplayer"])
class StaleProcessesTest {
    private lateinit var directory: Path
    private lateinit var victim: Process
    private lateinit var command: String
    private lateinit var started: Instant
    private val child = listOf(
        Path.of(System.getProperty("java.home"), "bin", if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java").toString(),
        "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "hang",
    )

    @BeforeMethod
    fun setup() {
        directory = Files.createTempDirectory("libreblock-stale-processes")
        victim = ProcessBuilder(child).start()
        val process = ProcessHandle.of(victim.pid()).orElseThrow()
        command = StaleProcesses.command(process)!!
        started = Instant.fromEpochMilliseconds(process.info().startInstant().orElseThrow().toEpochMilli())
    }

    @AfterMethod
    fun teardown() {
        if (victim.isAlive) victim.destroyForcibly()
        victim.waitFor()
        directory.toFile().deleteRecursively()
    }

    private fun record(command: String = this.command, started: Instant = this.started): RecordedProcess {
        return RecordedProcess("server", victim.pid(), port = 0, command = command, started = started)
    }

    private fun assertUnrelated(record: RecordedProcess) {
        StaleProcesses.write(directory, listOf(record))
        assertFalse(StaleProcesses.alive(record))
        assertTrue(StaleProcesses.detect(directory).isEmpty())
        assertTrue(StaleProcesses.kill(listOf(record)).isEmpty())
        assertTrue(victim.isAlive)
    }

    fun `a process that is being launched counts as its program`() {
        if (PlatformInfo.OS == OSTypes.WINDOWS) return
        val helper = Files.copy(Path.of("/bin/sh").toRealPath(), directory.resolve("jspawnhelper"))
        val process = ProcessBuilder(listOf(helper.toString(), "-c", "read line; exec \"$@\"", "sh") + child).start()
        try {
            while (process.toHandle().info().command().orElse("") != helper.toRealPath().toString()) Thread.sleep(1)
            process.outputStream.use { it.write('\n'.code) }
            assertEquals(StaleProcesses.command(process.toHandle()), command)
        } finally {
            process.destroyForcibly().waitFor()
        }
    }

    fun `does not kill a record with a different start time`() {
        assertUnrelated(record(started = started - 60.seconds))
    }

    fun `a record matches a start time a stepped clock moved by up to two seconds`() {
        for ((offset, matches) in mapOf((-3).seconds to false, (-2).seconds to true, 1.seconds to true, 2.seconds to true, 3.seconds to false)) {
            assertEquals(StaleProcesses.alive(record(started = started + offset)), matches, "$offset")
        }
    }

    fun `a server whose api refuses connections is asked to stop once it listens`() {
        val secret = ServerConfig.secret()
        val port = PortAllocator.allocate()
        ServerFiles.properties(directory, mapOf("management-server-port" to "$port", "management-server-secret" to secret))
        val methods = LinkedBlockingQueue<String>()
        StaleProcesses.requestStop(directory, record())
        StaleProcesses.requestStop(directory, record())
        Thread.sleep(1500)
        FakeManagement(port, secret) { method, id, _, output ->
            methods += method
            FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"result":true}""")
        }
        assertEquals(methods.poll(30, TimeUnit.SECONDS), "minecraft:server/stop")
        assertNull(methods.poll(2, TimeUnit.SECONDS))
        assertTrue(victim.isAlive)
    }

    fun `the world list asks the server of a client that died while playing to stop`() {
        val secret = ServerConfig.secret()
        val port = PortAllocator.allocate()
        ServerFiles.properties(directory, mapOf("management-server-port" to "$port", "management-server-secret" to secret))
        val methods = LinkedBlockingQueue<String>()
        FakeManagement(port, secret) { method, id, _, output ->
            methods += method
            FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"result":true}""")
        }
        StaleProcesses.write(directory, listOf(record()))
        fun list() = WorldFiles.summary(null, "world", directory, directory.resolve(ServerConfig.WORLD), SymlinkAllowList.parse(emptyList()))
        WorldLock.acquire(directory).use { list() }
        assertNull(methods.poll(2, TimeUnit.SECONDS))
        list()
        assertEquals(methods.poll(10, TimeUnit.SECONDS), "minecraft:server/stop")
    }

    fun `a server left by an earlier client gets its time to save and end`() {
        val secret = ServerConfig.secret()
        val port = PortAllocator.allocate()
        ServerFiles.properties(directory, mapOf("management-server-port" to "$port", "management-server-secret" to secret))
        FakeManagement(port, secret) { _, id, _, output ->
            FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"result":true}""")
            thread { Thread.sleep(1000); victim.destroy() }
        }
        assertTrue(StaleProcesses.stop(directory, listOf(record()), 30.seconds).isEmpty())
        assertTrue(victim.waitFor(10, TimeUnit.SECONDS))
    }

    fun `a server that ignores the stop is returned after its time`() {
        val secret = ServerConfig.secret()
        val port = PortAllocator.allocate()
        ServerFiles.properties(directory, mapOf("management-server-port" to "$port", "management-server-secret" to secret))
        FakeManagement(port, secret) { _, id, _, output -> FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"result":true}""") }
        assertEquals(StaleProcesses.stop(directory, listOf(record()), 2.seconds), listOf(record()))
        assertTrue(victim.isAlive)
    }

    fun `a server that can not be asked is not waited for`() {
        for (properties in listOf(null, "management-server-port=\\u12")) {
            properties?.let { Files.writeString(directory.resolve(ServerFiles.PROPERTIES), it) }
            val start = System.nanoTime()
            assertEquals(StaleProcesses.stop(directory, listOf(record()), 60.seconds), listOf(record()))
            assertTrue(System.nanoTime() - start < 20.seconds.inWholeNanoseconds)
        }
    }

    fun `does not kill a record with a different command`() {
        assertUnrelated(record(command = "$command.impostor"))
    }

    fun `does not kill a record missing its start time`() {
        Files.writeString(directory.resolve(StaleProcesses.FILE), "server.pid=${victim.pid()}\nserver.port=0\nserver.command=$command\n")
        assertTrue(StaleProcesses.read(directory).isEmpty())
        assertTrue(StaleProcesses.detect(directory).isEmpty())
        assertTrue(victim.isAlive)
    }

    fun `does not kill a record missing its command`() {
        Files.writeString(directory.resolve(StaleProcesses.FILE), "server.pid=${victim.pid()}\nserver.port=0\nserver.started=${started.toEpochMilliseconds()}\n")
        assertTrue(StaleProcesses.read(directory).isEmpty())
        assertTrue(StaleProcesses.detect(directory).isEmpty())
        assertTrue(victim.isAlive)
    }

    fun `a server still needs its world until the recorded time`() {
        val now = Clock.System.now()
        val keeps = mapOf(null to false, now - 1.seconds to false, now + 60.seconds to true, Instant.DISTANT_FUTURE to true)
        for ((keep, busy) in keeps) {
            StaleProcesses.write(directory, listOf(record().copy(keep = keep)))
            assertEquals(StaleProcesses.busy(directory, now)?.pid, if (busy) victim.pid() else null, "$keep")
        }
        victim.destroyForcibly().waitFor()
        assertNull(StaleProcesses.busy(directory, now))
    }

    fun `writes both identity fields`() {
        val value = record()
        StaleProcesses.write(directory, listOf(value))

        val text = Files.readString(directory.resolve(StaleProcesses.FILE))
        assertTrue(text.contains("server.command=$command"))
        assertTrue(text.contains("server.started=${started.toEpochMilliseconds()}"))
        assertEquals(StaleProcesses.read(directory), listOf(value))
        assertTrue(StaleProcesses.alive(value))
    }

    fun `a new record replaces the old one in one step`() {
        StaleProcesses.write(directory, listOf(record()))
        val earlier = Files.createLink(directory.resolve("earlier"), directory.resolve(StaleProcesses.FILE)) // sees every write into the old file
        val before = Files.readString(earlier)
        StaleProcesses.write(directory, listOf(record().copy(port = 5)))
        assertEquals(Files.readString(earlier), before)
        assertEquals(StaleProcesses.read(directory).single().port, 5)
    }
}
