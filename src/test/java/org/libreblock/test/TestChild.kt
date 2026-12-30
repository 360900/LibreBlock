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
package org.libreblock.test

import java.nio.file.Files
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.io.path.readText
import kotlin.test.assertEquals
import kotlin.test.assertTrue

object TestChild {
    /** Waits for the child without either of its output pipes being able to hold it up. */
    fun output(builder: ProcessBuilder, name: String, seconds: Long = 60): String {
        val log = Files.createTempFile("child-", ".log")
        try {
            val child = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start()
            val finished = try {
                child.waitFor(seconds, SECONDS)
            } finally {
                if (child.isAlive) assertTrue(child.destroyForcibly().waitFor(5, SECONDS), "$name (${child.pid()}) did not stop")
            }
            val output = log.readText()
            if (!finished) throw AssertionError("$name did not finish:\n$output")
            assertEquals(0, child.exitValue(), "$name:\n$output")
            return output
        } finally {
            Files.deleteIfExists(log)
        }
    }
}
