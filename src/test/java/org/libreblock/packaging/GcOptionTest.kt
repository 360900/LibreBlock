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

package org.libreblock.packaging

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File

@DisabledOnOs(OS.WINDOWS)
class GcOptionTest {
    @TempDir
    lateinit var dir: File

    private fun run(command: String, vararg args: String): String {
        val script = File("packaging/gc.sh").absolutePath
        val process = ProcessBuilder("sh", "-c", ". \"$script\"; $command \"$@\"", "sh", *args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        assertEquals(0, process.waitFor(), output)
        return output
    }

    @Test
    fun `zgc from 10 GiB`() {
        assertEquals("-XX:+UseZGC", run("gc_option", "10485760", ""))
        assertEquals("-XX:+UseZGC", run("gc_option", "15564048", "-Dlibreblock.debug=true -XX:+UseStringDeduplication"))
    }

    @Test
    fun `g1 below 10 GiB`() {
        assertEquals("", run("gc_option", "10485759", ""))
        assertEquals("", run("gc_option", "8023552", ""))
        assertEquals("", run("gc_option", "", ""))
    }

    @Test
    fun `own collector or heap`() {
        assertEquals("", run("gc_option", "33554432", "-XX:+UseG1GC"))
        assertEquals("", run("gc_option", "33554432", "-Dx=y -XX:+UseShenandoahGC"))
        assertEquals("", run("gc_option", "33554432", "-Xmx2G"))
        assertEquals("", run("gc_option", "33554432", "-XX:MaxRAMPercentage=50"))
    }

    private fun root(memory: Long, group: String, vararg limits: Pair<String, String>): File {
        for ((path, text) in listOf("proc/meminfo" to "MemTotal:       $memory kB\nMemFree: 1 kB\n", "proc/self/cgroup" to group) + limits) {
            dir.resolve(path).apply { parentFile.mkdirs(); writeText("$text\n") }
        }
        return dir
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `memory of the machine without a limit`() {
        assertEquals("33554432", run("memory_kib", root(33554432, "0::/user.slice", "sys/fs/cgroup/user.slice/memory.max" to "max").path))
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `memory of a container`() {
        assertEquals("2097152", run("memory_kib", root(33554432, "0::/", "sys/fs/cgroup/memory.max" to "2147483648").path))
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `memory limit of an outer group`() {
        val root = root(33554432, "1:net_cls:/\n0::/a.slice/b.scope", "sys/fs/cgroup/a.slice/memory.max" to "4294967296", "sys/fs/cgroup/a.slice/b.scope/memory.max" to "max")
        assertEquals("4194304", run("memory_kib", root.path))
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `memory limit of a version 1 group`() {
        val root = root(33554432, "5:cpu,memory:/docker/x\n1:name=systemd:/", "sys/fs/cgroup/memory/memory.limit_in_bytes" to "9223372036854771712", "sys/fs/cgroup/memory/docker/x/memory.limit_in_bytes" to "10737418240")
        assertEquals("10485760", run("memory_kib", root.path))
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a limit above the memory of the machine does not count`() {
        assertEquals("8023552", run("memory_kib", root(8023552, "0::/", "sys/fs/cgroup/memory.max" to "17179869184").path))
    }
}
