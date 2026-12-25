/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.packaging

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File

@DisabledOnOs(OS.WINDOWS)
class FindJavaTest {
    @TempDir
    lateinit var dir: File

    private fun java(name: String, version: String): String {
        val file = dir.resolve(name)
        file.writeText("#!/bin/sh\necho 'Picked up JAVA_TOOL_OPTIONS: -Dx=y' >&2\necho 'openjdk version \"$version\" 2026-01-20' >&2\n")
        file.setExecutable(true)
        return file.path
    }

    private fun run(vararg candidates: String): Pair<Int, String> {
        val script = File("packaging/find-java.sh").absolutePath
        val process = ProcessBuilder("sh", "-c", ". \"$script\"; find_java \"$@\"", "sh", "25", *candidates).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        return Pair(process.waitFor(), output)
    }

    @Test
    fun `skips old java`() {
        val java21 = java("java21", "21.0.13.1")
        val java25 = java("java25", "25.0.2")
        assertEquals(Pair(0, java25), run(dir.resolve("missing").path, java21, java25, java("java26", "26")))
    }

    @Test
    fun `fails naming the needed version`() {
        val java21 = java("java21", "21.0.13.1")
        assertEquals(Pair(1, "ERROR: LibreBlock needs Java 25 or newer, but found Java 21 at $java21. Install Java 25 and put it on PATH, or set JAVA_HOME to it."), run(java21, java("java8", "1.8.0_402")))
    }

    @Test
    fun `fails without java`() {
        assertEquals(Pair(1, "ERROR: LibreBlock needs Java 25 or newer. Install Java 25 and put it on PATH, or set JAVA_HOME to it."), run("", dir.path))
    }

    @Test
    fun `a java that does not run here is named as such`() {
        val broken = dir.resolve("broken").apply { writeText("#!/nowhere/ld-linux.so\n"); setExecutable(true) }.path
        assertEquals(Pair(1, "ERROR: LibreBlock needs Java 25 or newer, but the one at $broken does not start. Install Java 25 and put it on PATH, or set JAVA_HOME to it."), run(broken))
    }

    @Test
    fun `accepts early access version`() {
        val ea = java("java25ea", "25-ea")
        assertEquals(Pair(0, ea), run(ea))
    }
}
