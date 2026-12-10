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

package org.libreblock.util.crash

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.eros.Eros
import org.libreblock.gui.eros.crash.ErosCrashReport.Companion.crash
import org.libreblock.gui.eros.util.JavaFXInitializer
import org.libreblock.terminal.RunConfiguration
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.test.assertEquals

class CrashReportTest {

    @Test
    fun `crash writes report without starting JavaFX`() {
        val home = Files.createTempDirectory("libreblock-crash-report")
        val output = home.resolve("output.log")
        val java = ProcessHandle.current().info().command().orElse("java")
        val process = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), CrashReportProcess::class.java.name, home.toString())
            .redirectErrorStream(true)
            .redirectOutput(output.toFile())
            .start()
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Crash process did not exit")
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }

        val log = Files.readString(output)
        assertTrue("JAVAFX_INITIALIZED=false" in log, log)

        val reports = home.resolve("crash-reports")
        assertTrue(reports.exists())
        val files = Files.list(reports).use { it.toList() }
        assertEquals(1, files.size)
        assertTrue(files.single().isRegularFile())
        assertTrue("RuntimeException: crash test" in Files.readString(files.single()))

        Files.walk(home).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) }
    }
}

object CrashReportProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        RunConfiguration.home = Path.of(args[0])
        Eros.disabled = true
        Runtime.getRuntime().addShutdownHook(Thread {
            println("JAVAFX_INITIALIZED=${JavaFXInitializer.initialized}")
        })
        try {
            RuntimeException("crash test").crash()
        } finally {
            println("JAVAFX_INITIALIZED=${JavaFXInitializer.initialized}")
            Runtime.getRuntime().halt(0)
        }
    }
}
