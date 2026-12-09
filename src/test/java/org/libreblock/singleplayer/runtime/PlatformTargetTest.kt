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
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlatformTargetTest {
    private val v3Flags = setOf("avx", "avx2", "bmi1", "bmi2", "f16c", "fma", "movbe", "abm", "xsave", "popcnt", "sse4_1", "sse4_2")

    @Test
    fun `linux x86-64`() {
        assertEquals(PlatformTarget.LINUX_X86_64, PlatformTarget.of(OSTypes.LINUX, Architectures.AMD64))
    }

    @Test
    fun `linux x86-64-v3`() {
        assertEquals(PlatformTarget.LINUX_X86_64_V3, PlatformTarget.of(OSTypes.LINUX, Architectures.AMD64, true))
    }

    @Test
    fun `linux aarch64`() {
        assertEquals(PlatformTarget.LINUX_AARCH64, PlatformTarget.of(OSTypes.LINUX, Architectures.AARCH64))
    }

    @Test
    fun `windows arm64`() {
        assertEquals(PlatformTarget.WINDOWS_AARCH64, PlatformTarget.of(OSTypes.WINDOWS, Architectures.AARCH64))
    }

    @Test
    fun `windows x86-64-v3`() {
        assertEquals(PlatformTarget.WINDOWS_X86_64_V3, PlatformTarget.of(OSTypes.WINDOWS, Architectures.AMD64, true))
    }

    @Test
    fun `macos apple silicon`() {
        assertEquals(PlatformTarget.MACOS_AARCH64, PlatformTarget.of(OSTypes.MAC, Architectures.AARCH64))
    }

    @Test
    fun `intel macos is unsupported`() {
        assertNull(PlatformTarget.of(OSTypes.MAC, Architectures.AMD64))
        assertNull(PlatformTarget.of(OSTypes.MAC, Architectures.AMD64, true))
    }

    @Test
    fun `32 bit linux is unsupported`() {
        assertNull(PlatformTarget.of(OSTypes.LINUX, Architectures.X86))
    }

    @Test
    fun `x86-64-v3 requires every flag`() {
        assertTrue(PlatformTarget.supportsX86_64V3(v3Flags))
        assertFalse(PlatformTarget.supportsX86_64V3(v3Flags - "avx2"))
        assertFalse(PlatformTarget.supportsX86_64V3(emptySet()))
    }
}
