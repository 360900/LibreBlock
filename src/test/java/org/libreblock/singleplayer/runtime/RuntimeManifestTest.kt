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
    private val sha256 = "8328d3786ed3379df2945fce500f0c46001152a45dd0b575722e552da7cf802e"

    @Test
    fun `pinned releases`() {
        assertEquals(1, manifest.schema)
        assertEquals("0.2.2+26.4-26.70", manifest.pumpkin.version)
        assertEquals("2026-12-10", manifest.pumpkin.released)
        assertEquals(778, manifest.pumpkin.protocol)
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
        assertEquals(143272632, assets.getValue("linux-x86_64").size)
        assertEquals(143908728, assets.getValue("linux-x86_64-v3").size)
        assertEquals(138426120, assets.getValue("linux-aarch64").size)
        assertEquals(126588928, assets.getValue("windows-x86_64").size)
        assertEquals(128151552, assets.getValue("windows-x86_64-v3").size)
        assertEquals(108106752, assets.getValue("windows-aarch64").size)
        assertEquals(112923792, assets.getValue("macos-aarch64").size)
        assertEquals(139568864, assets.getValue("android-aarch64").size)
        assertEquals(48835170, manifest.viaProxy.assets.getValue("universal").size)
        assertEquals(50902974, manifest.viaProxy.assets.getValue("java8").size)
    }

    @Test
    fun `pinned hashes`() {
        assertEquals(sha256, manifest.pumpkin.assets.getValue("linux-x86_64").sha256)
        assertEquals("12f8094abaca98bd0284894378caa427c1f3e38ac1eda15f5ef73fbf3ffb2359", manifest.pumpkin.assets.getValue("macos-aarch64").sha256)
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
