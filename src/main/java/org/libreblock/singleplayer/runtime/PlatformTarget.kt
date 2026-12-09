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

import de.bixilon.kutil.os.Architectures
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import java.nio.file.Files
import java.nio.file.Path

enum class PlatformTarget(val id: String) {
    LINUX_X86_64("linux-x86_64"),
    LINUX_X86_64_V3("linux-x86_64-v3"),
    LINUX_AARCH64("linux-aarch64"),
    WINDOWS_X86_64("windows-x86_64"),
    WINDOWS_X86_64_V3("windows-x86_64-v3"),
    WINDOWS_AARCH64("windows-aarch64"),
    MACOS_AARCH64("macos-aarch64"),
    ;

    companion object {
        private val X86_64_V3_FLAGS = setOf("avx", "avx2", "bmi1", "bmi2", "f16c", "fma", "movbe", "abm", "xsave", "popcnt", "sse4_1", "sse4_2")

        fun of(os: OSTypes, architecture: Architectures, x86_64_v3: Boolean = false): PlatformTarget? = when (os) {
            OSTypes.LINUX -> when (architecture) {
                Architectures.AMD64 -> if (x86_64_v3) LINUX_X86_64_V3 else LINUX_X86_64
                Architectures.AARCH64 -> LINUX_AARCH64
                else -> null
            }

            OSTypes.WINDOWS -> when (architecture) {
                Architectures.AMD64 -> if (x86_64_v3) WINDOWS_X86_64_V3 else WINDOWS_X86_64
                Architectures.AARCH64 -> WINDOWS_AARCH64
                else -> null
            }

            OSTypes.MAC -> if (architecture == Architectures.AARCH64) MACOS_AARCH64 else null
            else -> null
        }

        fun current(): PlatformTarget? = of(PlatformInfo.OS, PlatformInfo.ARCHITECTURE, supportsX86_64V3())

        fun supportsX86_64V3(flags: Set<String> = cpuFlags()): Boolean = flags.containsAll(X86_64_V3_FLAGS)

        private fun cpuFlags(): Set<String> {
            if (PlatformInfo.OS != OSTypes.LINUX || PlatformInfo.ARCHITECTURE != Architectures.AMD64) return emptySet()
            val cpuInfo = try {
                Files.readString(Path.of("/proc/cpuinfo"))
            } catch (_: Exception) {
                return emptySet()
            }
            val flags = cpuInfo.lineSequence().firstOrNull { it.startsWith("flags") } ?: return emptySet()
            return flags.substringAfter(':').trim().split(' ').filter { it.isNotEmpty() }.toSet()
        }
    }
}
