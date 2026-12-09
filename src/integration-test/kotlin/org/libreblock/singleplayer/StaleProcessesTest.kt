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
import org.libreblock.singleplayer.process.ProcessTestChild
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Test(groups = ["singleplayer"])
class StaleProcessesTest {
    private lateinit var directory: Path
    private lateinit var victim: Process
    private lateinit var command: String
    private lateinit var started: Instant

    @BeforeMethod
    fun setup() {
        directory = Files.createTempDirectory("libreblock-stale-processes")
        val java = Path.of(System.getProperty("java.home"), "bin", if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java")
        victim = ProcessBuilder(java.toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "hang").start()
        val info = ProcessHandle.of(victim.pid()).orElseThrow().info()
        command = info.command().orElseThrow()
        started = Instant.fromEpochMilliseconds(info.startInstant().orElseThrow().toEpochMilli())
    }

    @AfterMethod
    fun teardown() {
        if (victim.isAlive) victim.destroyForcibly()
        victim.waitFor()
        directory.toFile().deleteRecursively()
    }

    private fun record(command: String = this.command, started: Instant = this.started): RecordedProcess {
        return RecordedProcess("pumpkin", victim.pid(), port = 0, command = command, started = started)
    }

    private fun assertUnrelated(record: RecordedProcess) {
        StaleProcesses.write(directory, listOf(record))
        assertFalse(StaleProcesses.alive(record))
        assertTrue(StaleProcesses.detect(directory).isEmpty())
        assertTrue(StaleProcesses.kill(listOf(record)).isEmpty())
        assertTrue(victim.isAlive)
    }

    fun `does not kill a record with a different start time`() {
        assertUnrelated(record(started = started - 60.seconds))
    }

    fun `does not kill a record with a different command`() {
        assertUnrelated(record(command = "$command.impostor"))
    }

    fun `does not kill a record missing its start time`() {
        Files.writeString(directory.resolve(StaleProcesses.FILE), "pumpkin.pid=${victim.pid()}\npumpkin.port=0\npumpkin.command=$command\n")
        assertTrue(StaleProcesses.read(directory).isEmpty())
        assertTrue(StaleProcesses.detect(directory).isEmpty())
        assertTrue(victim.isAlive)
    }

    fun `does not kill a record missing its command`() {
        Files.writeString(directory.resolve(StaleProcesses.FILE), "pumpkin.pid=${victim.pid()}\npumpkin.port=0\npumpkin.started=${started.toEpochMilliseconds()}\n")
        assertTrue(StaleProcesses.read(directory).isEmpty())
        assertTrue(StaleProcesses.detect(directory).isEmpty())
        assertTrue(victim.isAlive)
    }

    fun `writes both identity fields`() {
        val value = record()
        StaleProcesses.write(directory, listOf(value))

        val text = Files.readString(directory.resolve(StaleProcesses.FILE))
        assertTrue(text.contains("pumpkin.command=$command"))
        assertTrue(text.contains("pumpkin.started=${started.toEpochMilliseconds()}"))
        assertEquals(StaleProcesses.read(directory), listOf(value))
        assertTrue(StaleProcesses.alive(value))
    }
}
