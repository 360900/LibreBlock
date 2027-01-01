/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.packaging

import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File

/** The oldest libraries the Linux packages declare for [architecture], as nfpm names it. */
internal class PackageFloors(architecture: String) {
    private val line = File("packaging/linux/build.sh").readLines().first { it.trim().startsWith("$architecture)") }
    val glibc = declared("GLIBC")
    val glibcxx = declared("GLIBCXX")
    private val gcc = declared("GCC")

    private fun declared(name: String) = version(Regex("""\b$name=([\d.]+)""").find(line)!!.groupValues[1])

    /** Debian's packages have the version of GCC, not the one of its library. */
    fun checkGcc() {
        val first = RELEASES[glibcxx] ?: error("Add the release of GCC that brought GLIBCXX ${glibcxx.joinToString(".")}")
        assertTrue(VERSIONS.compare(gcc, first) >= 0, "GLIBCXX ${glibcxx.joinToString(".")} came with GCC ${first.joinToString(".")}, the deb declares ${gcc.joinToString(".")}")
    }

    companion object {
        val VERSIONS = Comparator<List<Int>> { a, b -> a.zip(b).firstOrNull { it.first != it.second }?.let { it.first - it.second } ?: (a.size - b.size) }

        // https://gcc.gnu.org/onlinedocs/libstdc++/manual/abi.html
        private val RELEASES = mapOf(
            "3.4.21" to "5", "3.4.22" to "6", "3.4.23" to "7", "3.4.24" to "7.2", "3.4.25" to "8", "3.4.26" to "9", "3.4.27" to "9.2", "3.4.28" to "9.3",
            "3.4.29" to "11", "3.4.30" to "12", "3.4.31" to "13", "3.4.32" to "13.2", "3.4.33" to "14", "3.4.34" to "15",
        ).entries.associate { version(it.key) to version(it.value) }

        fun version(text: String) = text.split('.').map(String::toInt)
    }
}
