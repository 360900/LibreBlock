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

package org.libreblock.singleplayer.server

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.singleplayer.runtime.InstalledRuntime
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/**
 * The server's dynamic class data sharing archive (AppCDS) for one runtime, Java and launch options: while none exists, the server records the
 * classes it loaded when it exits; every later start maps them instead of loading and verifying them again. The JVM checks each archived class
 * against the bytes its class loader defines and loads a changed one normally, so other mods or settings in a world only make it start as without.
 */
class ClassArchive(val directory: Path, val key: String) {
    val file: Path = directory.resolve("$key$SUFFIX")

    /** Where this start records the archive; null when it maps an existing one. */
    val recording: Path? = if (Files.isRegularFile(file)) null else directory.resolve("$key-${UUID.randomUUID()}$PART")

    @Volatile
    private var committed = false

    fun options(): List<String> = recording?.let { listOf("-XX:ArchiveClassesAtExit=$it") } ?: listOf("-XX:SharedArchiveFile=$file")

    /** Creates the folder of a recording and deletes the recordings a killed client left (the JVM writes one only while it exits). */
    fun prepare(now: Long = System.currentTimeMillis()) {
        if (recording == null) return
        Files.createDirectories(directory)
        Files.newDirectoryStream(directory, "*$PART").use { parts -> for (part in parts) if (modified(part) < now - STALE_MILLIS) ignoreAll { Files.deleteIfExists(part) } }
    }

    /** After the server exited: keeps the recording of a clean exit ([exitCode] 0) as the archive and deletes the archives of other keys. */
    @Synchronized
    fun commit(exitCode: Int?) {
        val recording = recording ?: return
        if (committed) return
        committed = true
        try {
            if (exitCode != 0 || !Files.isRegularFile(recording) || Files.size(recording) == 0L) return
            try {
                Files.move(recording, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(recording, file, StandardCopyOption.REPLACE_EXISTING)
            }
            Files.newDirectoryStream(directory, "*$SUFFIX").use { archives -> for (archive in archives) if (archive != file) ignoreAll { Files.deleteIfExists(archive) } }
        } finally {
            ignoreAll { Files.deleteIfExists(recording) }
        }
    }

    companion object {
        const val SUFFIX = ".jsa"
        const val PART = ".jsa.part"
        const val DIRECTORY = "cds"
        private const val STALE_MILLIS = 24L * 60 * 60 * 1000

        /** The archive of [runtime] started with [options] on the Java at [java]: a new runtime, Java or option gets a new archive. */
        fun of(runtime: InstalledRuntime, options: List<String>, java: Path = FabricServer.java(), version: String = Runtime.version().toString()): ClassArchive {
            val digest = MessageDigest.getInstance("SHA-256")
            val files = listOf(runtime.server) + runtime.libraries.map { it.file } + runtime.mods
            for (part in listOf(java.toString(), version) + options + files.map { "${it.fileName}:${size(it)}:${modified(it)}" }) {
                digest.update(part.toByteArray(UTF_8))
                digest.update(0)
            }
            return ClassArchive(runtime.unpacked.resolveSibling(DIRECTORY), digest.digest().toHex().substring(0, 16))
        }

        private fun size(file: Path) = try {
            Files.size(file)
        } catch (_: Exception) {
            -1L
        }

        private fun modified(file: Path) = try {
            Files.getLastModifiedTime(file).toMillis()
        } catch (_: Exception) {
            -1L
        }
    }
}
