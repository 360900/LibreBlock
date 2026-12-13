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

package org.libreblock.gui.rendering.system.opengl.shader.cache

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.*
import kotlin.test.*

class ProgramStoreTest {
    private val root: Path = Files.createTempDirectory("libreblock-programs")
    private val source = ProgramSource(listOf(ProgramSource.Stage(VERTEX, "#version 330\nvoid main() {}\n"), ProgramSource.Stage(FRAGMENT, "#version 330\nout vec4 c;\nvoid main() { c = vec4(1); }\n")))
    private val binary = ProgramStore.Binary(0x8740, ByteArray(300) { it.toByte() })

    @AfterTest
    fun cleanup() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun `key changes with any stage code, type or order`() {
        val same = ProgramSource(source.stages.map { it.copy() })
        assertEquals(source.key, same.key)
        assertEquals(64, source.key.length)
        assertNotEquals(source.key, ProgramSource(listOf(source.stages[0], source.stages[1].copy(code = source.stages[1].code + "\n"))).key)
        assertNotEquals(source.key, ProgramSource(listOf(source.stages[0].copy(type = GEOMETRY), source.stages[1])).key)
        assertNotEquals(source.key, ProgramSource(source.stages.reversed()).key)
    }

    @Test
    fun `sources and binaries read back`() {
        val store = ProgramStore(root, DRIVER)
        assertNull(store.readSource(source.key))
        assertNull(store.readBinary(source.key))
        store.writeSource(source)
        store.writeBinary(source.key, binary)
        assertEquals(source, store.readSource(source.key))
        val read = assertNotNull(store.readBinary(source.key))
        assertEquals(binary.format, read.format)
        assertContentEquals(binary.data, read.data)
        assertEquals(emptyList(), root.walk().filter { it.name.endsWith(".tmp") }.toList())
    }

    @Test
    fun `other driver does not see the binaries`() {
        ProgramStore(root, DRIVER).writeBinary(source.key, binary)
        val updated = ProgramStore(root, "$DRIVER.1")
        assertNotEquals(ProgramStore(root, DRIVER).driver, updated.driver)
        assertNull(updated.readBinary(source.key))
    }

    @Test
    fun `broken binary reads as missing and is deleted`() {
        val store = ProgramStore(root, DRIVER)
        store.writeBinary(source.key, binary)
        val file = store.driver / "${source.key}.bin"
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1] + 1).toByte()
        file.writeBytes(bytes)
        assertNull(store.readBinary(source.key))
        assertFalse(file.exists())

        store.writeBinary(source.key, binary)
        file.writeBytes(file.readBytes().copyOf(20))
        assertNull(store.readBinary(source.key))
    }

    @Test
    fun `source under another key reads as missing`() {
        val store = ProgramStore(root, DRIVER)
        store.writeSource(source)
        val other = "0".repeat(64)
        (root / "sources" / "${source.key}.glsl").moveTo(root / "sources" / "$other.glsl")
        assertNull(store.readSource(other))
    }

    @Test
    fun `manifest keeps the keys in order and drops anything else`() {
        val store = ProgramStore(root, DRIVER)
        assertEquals(emptyList(), store.readManifest())
        val keys = listOf(source.key, "f".repeat(64))
        store.writeManifest(keys)
        assertEquals(keys, store.readManifest())
        (root / "world.list").writeText("${source.key}\nnot a key\n\n${"a".repeat(63)}\n")
        assertEquals(listOf(source.key), store.readManifest())
    }

    @Test
    fun `prune deletes what is not kept and other drivers`() {
        val kept = ProgramSource(listOf(ProgramSource.Stage(VERTEX, "kept")))
        val old = ProgramStore(root, "old driver")
        old.writeBinary(kept.key, binary)
        val store = ProgramStore(root, DRIVER)
        for (it in listOf(source, kept)) {
            store.writeSource(it)
            store.writeBinary(it.key, binary)
        }
        store.writeManifest(listOf(kept.key))
        store.prune(setOf(kept.key))
        assertFalse(old.driver.exists())
        assertNull(store.readSource(source.key))
        assertNull(store.readBinary(source.key))
        assertEquals(kept, store.readSource(kept.key))
        assertNotNull(store.readBinary(kept.key))
        assertEquals(listOf(kept.key), store.readManifest())
    }

    private companion object {
        const val VERTEX = 0x8B31
        const val FRAGMENT = 0x8B30
        const val GEOMETRY = 0x8DD9
        const val DRIVER = "AMD\nAMD Radeon RX 7900 XTX (radeonsi, navi31)\n4.6 Mesa 26.3.2\n1"
    }
}
