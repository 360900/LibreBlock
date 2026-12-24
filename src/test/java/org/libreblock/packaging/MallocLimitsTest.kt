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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import java.io.File

@DisabledOnOs(OS.WINDOWS)
class MallocLimitsTest {

    private fun limits(vararg own: Pair<String, String>): List<String> {
        val script = File("packaging/malloc.sh").absolutePath
        val builder = ProcessBuilder("sh", "-c", ". \"$script\"; malloc_limits; sh -c 'echo \$MALLOC_ARENA_MAX \$MALLOC_TRIM_THRESHOLD_ \$MALLOC_MMAP_THRESHOLD_'").redirectErrorStream(true)
        builder.environment().keys.removeIf { it.startsWith("MALLOC_") }
        builder.environment() += own
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readText().trim()
        assertEquals(0, process.waitFor(), output)
        return output.split(" ")
    }

    @Test
    fun `the java process gets the limits`() = assertEquals(listOf("4", "1048576", "1048576"), limits())

    @Test
    fun `own values stay`() = assertEquals(listOf("16", "1048576", "33554432"), limits("MALLOC_ARENA_MAX" to "16", "MALLOC_MMAP_THRESHOLD_" to "33554432"))
}
