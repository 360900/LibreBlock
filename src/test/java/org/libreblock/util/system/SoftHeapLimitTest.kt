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

package org.libreblock.util.system

import com.sun.management.HotSpotDiagnosticMXBean
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.management.ManagementFactory

class SoftHeapLimitTest {
    private val mib = 1L shl 20

    @Test
    fun `twice the live memory between 1 GiB and the default of zgc`() {
        assertEquals(1024 * mib, SoftHeapLimit.limit(0L, 8000 * mib))
        assertEquals(1024 * mib, SoftHeapLimit.limit(500 * mib, 8000 * mib))
        assertEquals(3000 * mib, SoftHeapLimit.limit(1500 * mib, 8000 * mib))
        assertEquals(7200 * mib, SoftHeapLimit.limit(5000 * mib, 8000 * mib))
        assertEquals(450 * mib, SoftHeapLimit.limit(300 * mib, 500 * mib))
    }

    /** The soft limits in MiB at the start, with 600 MiB in use, and after they were released, in a java process with [options]. */
    private fun run(vararg options: String): List<Long> {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val builder = ProcessBuilder(java, *options, "-cp", System.getProperty("java.class.path"), Process::class.java.name).redirectErrorStream(true)
        builder.environment() -= setOf("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS")
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor(), output)
        return output.trim().lines().map { it.toLong() / mib }
    }

    @Test
    fun `zgc without an own limit follows what is in use`() {
        val (start, full, released) = run("-XX:+UseZGC", "-XX:MaxRAM=8g", "-XX:-UseContainerSupport")
        assertEquals(1024, start)
        assertTrue(full in 1200..1400, "$full")
        assertEquals(1024, released)
    }

    @Test
    fun `a small heap still starts`() = assertEquals(460, run("-XX:+UseZGC", "-XX:MaxRAM=2g", "-XX:-UseContainerSupport", "-Dfill=1").first())

    @Test
    fun `own limits and other collectors stay as they are`() {
        assertEquals(1500, run("-XX:+UseZGC", "-Xmx1500m").first())
        assertEquals(1300, run("-XX:+UseZGC", "-XX:MaxRAM=8g", "-XX:-UseContainerSupport", "-XX:SoftMaxHeapSize=1300m").first())
        assertEquals(2048, run("-XX:+UseG1GC", "-XX:MaxRAM=8g", "-XX:-UseContainerSupport").first())
    }

    object Process {
        private var memory: List<ByteArray>? = null

        private fun print() = println(ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean::class.java).getVMOption("SoftMaxHeapSize").value)

        /** Not in [main]: its frame would keep the list. */
        private fun fill() {
            memory = List(Integer.getInteger("fill", 600)) { ByteArray(1 shl 20) }
        }

        /** The notification comes shortly after the collection. */
        private fun collect() {
            repeat(3) { System.gc() }
            Thread.sleep(300L)
        }

        @JvmStatic
        fun main(args: Array<String>) {
            SoftHeapLimit.start()
            print()
            fill()
            collect()
            print()
            memory = null
            collect()
            print()
        }
    }
}
