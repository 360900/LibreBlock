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
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RuntimeManifestTest {
    private val manifest = RuntimeManifest.PINNED
    private val sha256 = "3755df414cdece664223388a93421c5c674682f5b9264387416b8a9074cd8d59"

    @Test
    fun `pinned releases`() {
        assertEquals(1, manifest.schema)
        assertEquals("0.2.2+26.3-26.60", manifest.pumpkin.version)
        assertEquals("2026-11-08", manifest.pumpkin.released)
        assertEquals(777, manifest.pumpkin.protocol)
        assertEquals("3.4.14", manifest.viaProxy.version)
        assertEquals("2026-09-27", manifest.viaProxy.released)
        assertEquals(777, manifest.viaProxy.maxProtocol)
        assertEquals(RuntimeCompatibility.PUMPKIN_PROTOCOL, manifest.pumpkin.protocol)
        assertEquals(RuntimeCompatibility.BRIDGE_PROTOCOL, manifest.viaProxy.maxProtocol)
    }

    @Test
    fun `every target has a pumpkin asset`() {
        for (target in PlatformTarget.entries) {
            manifest.pumpkinAsset(target)
        }
    }

    @Test
    fun `pinned sizes`() {
        val assets = manifest.pumpkin.assets
        assertEquals(128961608, assets.getValue("linux-x86_64").size)
        assertEquals(129688304, assets.getValue("linux-x86_64-v3").size)
        assertEquals(124906104, assets.getValue("linux-aarch64").size)
        assertEquals(111292216, assets.getValue("windows-x86_64").size)
        assertEquals(112567616, assets.getValue("windows-x86_64-v3").size)
        assertEquals(94929216, assets.getValue("windows-aarch64").size)
        assertEquals(101392320, assets.getValue("macos-aarch64").size)
        assertEquals(125817776, assets.getValue("android-aarch64").size)
        assertEquals(48835170, manifest.viaProxy.assets.getValue("universal").size)
        assertEquals(50902974, manifest.viaProxy.assets.getValue("java8").size)
    }

    @Test
    fun `pinned hashes`() {
        assertEquals(sha256, manifest.pumpkin.assets.getValue("linux-x86_64").sha256)
        assertEquals("b9fc3db0dfd41867c60abedc901539ec08da54454d2e8550fbd8e43a1c3447e1", manifest.pumpkin.assets.getValue("macos-aarch64").sha256)
        assertEquals("2894bbfb2f4342f8fde887af6c689313efd5b0e46a8006775eea0e21e2948ab5", manifest.viaProxy.assets.getValue("universal").sha256)
    }

    @Test
    fun `asset names can not escape the runtime directory`() {
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("../pumpkin", "https://example.org/pumpkin", 1, sha256) }
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("nested/pumpkin", "https://example.org/pumpkin", 1, sha256) }
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("..", "https://example.org/pumpkin", 1, sha256) }
    }

    @Test
    fun `invalid hashes and sizes are rejected`() {
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("pumpkin", "https://example.org/pumpkin", 0, sha256) }
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("pumpkin", "https://example.org/pumpkin", 1, "abc") }
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("pumpkin", "https://example.org/pumpkin", 1, sha256.uppercase()) }
    }

    @Test
    fun `insecure urls are rejected`() {
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("pumpkin", "http://example.org/pumpkin", 1, sha256) }
        RuntimeAsset("pumpkin", "http://127.0.0.1:1234/pumpkin", 1, sha256)
    }
}
