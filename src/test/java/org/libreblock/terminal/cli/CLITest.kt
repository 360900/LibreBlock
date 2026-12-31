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

package org.libreblock.terminal.cli

import org.jline.reader.LineReader
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.io.IOError
import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.test.assertEquals

class CLITest {

    @Test
    @Timeout(10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    fun `a terminal that can not be read ends the input`() {
        var reads = 0
        val reader = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(LineReader::class.java)) { _, method, _ ->
            check(method.name == "readLine")
            reads++
            throw IOError(IOException("Input/output error"))
        } as LineReader
        CLI::class.java.getDeclaredMethod("pollLines", LineReader::class.java).apply { isAccessible = true }.invoke(CLI, reader)
        assertEquals(1, reads)
    }
}
