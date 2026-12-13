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

package org.libreblock.assets.util

import org.libreblock.assets.util.InputStreamUtil.readZipArchive
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class InputStreamUtilTest {

    private class Tracked(data: ByteArray) : ByteArrayInputStream(data) {
        var closed = false
        override fun close() {
            closed = true
        }
    }

    private fun zip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("a")); it.write(data); it.closeEntry() }
        return out.toByteArray()
    }

    @Test
    fun `zip archive is read and closed`() {
        val data = Random(1).nextBytes(1000)
        val stream = Tracked(zip(data))
        assertContentEquals(data, stream.readZipArchive()["a"])
        assertTrue(stream.closed)
    }

    @Test
    fun `truncated zip archive is closed`() {
        val zip = zip(Random(1).nextBytes(1000))
        val stream = Tracked(zip.copyOf(zip.size / 2))
        assertFailsWith<IOException> { stream.readZipArchive() }
        assertTrue(stream.closed)
    }
}
