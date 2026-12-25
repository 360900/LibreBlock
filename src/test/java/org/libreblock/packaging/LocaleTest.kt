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
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File

@EnabledOnOs(OS.LINUX)
class LocaleTest {
    @TempDir
    lateinit var dir: File

    /** LC_ALL behind the script on a system whose locale has [charmap]. */
    private fun locale(charmap: String?, own: String): String {
        if (charmap != null) dir.resolve("locale").apply { writeText("#!/bin/sh\necho $charmap\n"); setExecutable(true) }
        val builder = ProcessBuilder("/bin/sh", "-c", ". packaging/locale.sh; utf8_locale; echo \"\$LC_ALL\"")
        builder.environment() += mapOf("PATH" to dir.path, "LC_ALL" to own)
        return builder.start().inputStream.bufferedReader().readText().trim()
    }

    @Test
    fun `a plain locale becomes one with all letters`() = assertEquals("C.UTF-8", locale("ANSI_X3.4-1968", "C"))

    @Test
    fun `own locale stays`() = assertEquals("de_DE.UTF-8", locale("UTF-8", "de_DE.UTF-8"))

    @Test
    fun `nothing changes on a system without the command`() = assertEquals("C", locale(null, "C"))
}
