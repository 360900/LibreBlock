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

package org.libreblock.packaging

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File

@EnabledOnOs(OS.LINUX)
class AurStartScriptTest {
    @TempDir
    lateinit var directory: File

    /** What the installed script passes to java, one line per argument behind the allocator limits. */
    private fun start(options: String, vararg args: String): List<String> {
        for (name in listOf("gc.sh", "malloc.sh")) File("packaging/$name").copyTo(File(directory, name), overwrite = true)
        File(directory, "java").apply { writeText("#!/bin/sh\necho \$MALLOC_ARENA_MAX \$MALLOC_TRIM_THRESHOLD_ \$MALLOC_MMAP_THRESHOLD_\nprintf '%s\\n' \"\$@\"\n"); setExecutable(true) }
        val builder = ProcessBuilder("sh", "packaging/aur/libreblock-bin/libreblock.sh", *args).redirectErrorStream(true)
        builder.environment().keys.removeIf { it.startsWith("MALLOC_") || it.startsWith("JAVA_") || it.startsWith("JDK_") }
        builder.environment() += mapOf("LIBREBLOCK_LIB" to directory.path, "LIBREBLOCK_OPTS" to options, "PATH" to "$directory:${System.getenv("PATH")}")
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readLines()
        assertEquals(0, process.waitFor(), output.toString())
        return output
    }

    @Test
    fun `own heap limit, arguments and allocator limits reach java`() {
        assertEquals(listOf("4 1048576 1048576", "-XX:MaxGCPauseMillis=10", "-Xmx2G", "-Dx=y", "-jar", "$directory/libreblock.jar", "--home", "a b"), start("-Xmx2G -Dx=y", "--home", "a b"))
    }

    @Test
    fun `the collector is chosen like in the other packages`() {
        val memory = File("/proc/meminfo").readLines().first { it.startsWith("MemTotal:") }.split(Regex("\\s+"))[1].toLong()
        assertEquals(memory >= 10L shl 20, "-XX:+UseZGC" in start(""))
    }

    @Test
    fun `the package installs the script and what it reads`() {
        val build = File("packaging/aur/libreblock-bin/PKGBUILD").readText()
        for (path in listOf("packaging/aur/libreblock-bin/libreblock.sh", "packaging/gc.sh", "packaging/malloc.sh")) {
            assertTrue(File(path).isFile, path)
            assertTrue("\$_raw/$path\"" in build, path)
        }
        val process = ProcessBuilder("bash", "-c", "CARCH=x86_64; . packaging/aur/libreblock-bin/PKGBUILD; echo \${#source[@]} \${#sha256sums[@]}").start()
        val (sources, sums) = process.inputStream.bufferedReader().readText().trim().split(" ")
        assertEquals(sources, sums)
    }
}
