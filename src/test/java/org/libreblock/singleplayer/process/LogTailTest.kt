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

package org.libreblock.singleplayer.process

import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogTailTest {
    @Test
    fun `keeps only the newest lines in the ring buffer`() {
        val root = Files.createTempDirectory("libreblock-log-tail")
        try {
            val file = root.resolve("session.log")
            val log = LogTail("pumpkin", file, capacity = 3)
            try {
                for (line in listOf("one", "two", "three", "four", "five")) log.append(line)

                assertEquals(listOf("[pumpkin] three", "[pumpkin] four", "[pumpkin] five"), log.lines())
                assertEquals(
                    listOf("[pumpkin] one", "[pumpkin] two", "[pumpkin] three", "[pumpkin] four", "[pumpkin] five"),
                    Files.readAllLines(file),
                )
            } finally {
                log.close()
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `creates parent directories and prefixes every line`() {
        val root = Files.createTempDirectory("libreblock-log-tail")
        try {
            val file = root.resolve("nested").resolve("session.log")
            val log = LogTail("viaproxy", file)
            log.append("ready")
            log.close()

            assertTrue(Files.readString(file).contains("[viaproxy] ready"))
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
