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

import java.io.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import kotlin.io.path.*

/**
 * Program sources and driver binaries between runs: sources/KEY.glsl, DRIVER/KEY.bin and the keys a world used in world.list.
 * Binaries live in a directory named by the hash of the driver's identity, so another driver or driver version never sees them; keys hash the final sources, so a changed shader never matches an old binary.
 * Every file is written to a temporary file and moved in place, and checked on read: a broken file reads as missing and is deleted.
 */
class ProgramStore(val root: Path, driver: String) {
    val driver: Path = root / ProgramSource.hash(driver).substring(0, 16)
    private val sources = root / "sources"
    private val manifest = root / "world.list"

    fun readSource(key: String): ProgramSource? = read(sources / "$key.glsl") {
        check(readInt() == SOURCE_MAGIC)
        ProgramSource(List(readInt()) { ProgramSource.Stage(readInt(), String(readBlock(readInt()))) }).also { check(it.key == key) }
    }

    fun writeSource(source: ProgramSource) {
        val file = sources / "${source.key}.glsl"
        if (file.exists()) return
        write(file) {
            writeInt(SOURCE_MAGIC)
            writeInt(source.stages.size)
            for (stage in source.stages) {
                writeInt(stage.type)
                writeBlock(stage.code.toByteArray())
            }
        }
    }

    fun readBinary(key: String): Binary? = read(driver / "$key.bin") {
        check(readInt() == BINARY_MAGIC)
        val format = readInt()
        val crc = readLong()
        val data = readBlock(readInt())
        check(crc(data) == crc)
        Binary(format, data)
    }

    fun hasBinary(key: String) = (driver / "$key.bin").exists()

    fun writeBinary(key: String, binary: Binary) = write(driver / "$key.bin") {
        writeInt(BINARY_MAGIC)
        writeInt(binary.format)
        writeLong(crc(binary.data))
        writeBlock(binary.data)
    }

    fun readManifest(): List<String> = try {
        manifest.readLines().filter { KEY.matches(it) }
    } catch (_: IOException) {
        emptyList()
    }

    fun writeManifest(keys: Collection<String>) = write(manifest) { write(keys.joinToString("\n").toByteArray()) }

    /** Deletes the sources and binaries of keys not in [keep] and the binaries of other drivers */
    fun prune(keep: Set<String>) {
        if (!root.isDirectory()) return
        for (path in root.listDirectoryEntries()) {
            if (!path.isDirectory() || path == sources) continue
            if (path != driver) path.toFile().deleteRecursively() else delete(path, ".bin", keep)
        }
        delete(sources, ".glsl", keep)
    }

    private fun delete(directory: Path, extension: String, keep: Set<String>) {
        if (!directory.isDirectory()) return
        for (file in directory.listDirectoryEntries()) {
            if (file.name.endsWith(extension) && file.name.removeSuffix(extension) !in keep) file.deleteIfExists()
        }
    }

    private fun <T> read(file: Path, reader: DataInputStream.() -> T): T? {
        if (!file.exists()) return null
        return try {
            DataInputStream(BufferedInputStream(file.inputStream())).use { reader(it) }
        } catch (_: Exception) {
            file.deleteIfExists()
            null
        }
    }

    private fun write(file: Path, writer: DataOutputStream.() -> Unit) {
        try {
            file.parent.createDirectories()
            val temporary = Files.createTempFile(file.parent, file.name, ".tmp")
            try {
                DataOutputStream(BufferedOutputStream(temporary.outputStream())).use { writer(it) }
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                temporary.deleteIfExists()
            }
        } catch (_: IOException) {
        }
    }

    class Binary(val format: Int, val data: ByteArray)

    private companion object {
        const val SOURCE_MAGIC = 0x4C425053
        const val BINARY_MAGIC = 0x4C425042
        val KEY = Regex("[0-9a-f]{64}")

        fun DataInputStream.readBlock(length: Int): ByteArray {
            check(length in 0..MAX_SIZE)
            return ByteArray(length).also { readFully(it) }
        }

        fun DataOutputStream.writeBlock(data: ByteArray) {
            writeInt(data.size)
            write(data)
        }

        fun crc(data: ByteArray) = CRC32().apply { update(data) }.value

        const val MAX_SIZE = 64 shl 20
    }
}
