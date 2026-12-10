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

package org.libreblock.singleplayer.runtime

import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalPumpkinTest {
    @Test
    fun `reads a local runtime override`() {
        val binary = Files.createTempFile("pumpkin", ".bin")
        try {
            val local = LocalPumpkin.fromEnvironment { name ->
                when (name) {
                    LocalPumpkin.BINARY -> binary.toString()
                    LocalPumpkin.VERSION -> "0.2.2+26.4-26.70"
                    LocalPumpkin.PROTOCOL -> "778"
                    else -> null
                }
            }

            assertEquals(binary, local?.binary)
            assertEquals("0.2.2+26.4-26.70", local?.version)
            assertEquals(778, local?.protocol)
        } finally {
            Files.deleteIfExists(binary)
        }
    }

    @Test
    fun `defaults to the client protocol`() {
        val binary = Files.createTempFile("pumpkin", ".bin")
        try {
            val local = LocalPumpkin.fromEnvironment { name -> if (name == LocalPumpkin.BINARY) binary.toString() else null }

            assertEquals(RuntimeCompatibility.CLIENT_PROTOCOL, local?.protocol)
            assertEquals("local", local?.version)
        } finally {
            Files.deleteIfExists(binary)
        }
    }

    @Test
    fun `ignores missing binaries and invalid protocols`() {
        assertNull(LocalPumpkin.fromEnvironment { null })
        assertNull(LocalPumpkin.fromEnvironment { name -> if (name == LocalPumpkin.BINARY) "/does/not/exist" else null })

        val binary = Files.createTempFile("pumpkin", ".bin")
        try {
            val local = LocalPumpkin.fromEnvironment { name ->
                when (name) {
                    LocalPumpkin.BINARY -> binary.toString()
                    LocalPumpkin.PROTOCOL -> "nope"
                    else -> null
                }
            }
            assertEquals(RuntimeCompatibility.CLIENT_PROTOCOL, local?.protocol)
        } finally {
            Files.deleteIfExists(binary)
        }
    }
}
