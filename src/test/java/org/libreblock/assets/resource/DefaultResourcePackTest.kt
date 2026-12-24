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

package org.libreblock.assets.resource

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.HashTypes
import org.libreblock.util.http.DownloadUtil
import org.libreblock.util.json.Jackson
import java.io.FileNotFoundException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DefaultResourcePackTest {
    @Test
    fun `sets both timeouts before opening the response and disconnects on a missing release`() {
        val connection = object : HttpURLConnection(URI.create("http://127.0.0.1/").toURL()) {
            var disconnected = false

            override fun connect() = Unit
            override fun usingProxy() = false
            override fun disconnect() { disconnected = true }
            override fun getInputStream(): InputStream {
                assertTrue(connectTimeout in 1..30_000)
                assertTrue(readTimeout in 1..30_000)
                throw FileNotFoundException("missing release")
            }
        }

        assertFailsWith<FileNotFoundException> { DownloadUtil.open(connection) }
        assertTrue(connection.disconnected)
    }

    @Test
    fun `matches the built pack`() {
        val path = Path.of("build/pack/libreblock-pack-2.zip")
        assumeTrue(Files.isRegularFile(path))

        assertEquals(DefaultResourcePack.SIZE, Files.size(path))
        assertEquals(DefaultResourcePack.SHA512, HashTypes.SHA512.createDigest().digest(Files.readAllBytes(path)).toHex())
    }

    @Test
    fun `the tooltip background repeats only the inside of its art`() {
        val file = Path.of("pack/assets/minecraft/textures/gui/sprites/tooltip/background.png.mcmeta").toFile()
        val scaling = Jackson.MAPPER.readTree(file)["gui"]["scaling"]
        assertEquals(listOf("nine_slice", "100", "100", "9"), listOf("type", "width", "height", "border").map { scaling[it].asText() })
    }
}
