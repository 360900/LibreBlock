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

import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.assets.util.PathUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.nio.channels.ClosedByInterruptException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger

class ResourcePackDownload(
    private val size: Long,
    private val hash: String,
    private val type: String = FileAssetsTypes.RESOURCE_PACK,
    private val name: String = "asset",
    private val log: (LogLevels, String) -> Unit = { level, message -> Log.log(LogMessageType.ASSETS, level, message) },
) {
    private val failures: MutableSet<String> = mutableSetOf()

    /** What the download counts in an [AssetsProgress]. */
    val steps get() = (size / STEP).toInt() + 1

    /** The file of an earlier download, null without one. */
    @Synchronized
    fun stored(): Path? = PathUtil.getAssetsPath(hash, type).let { file -> optional { file.takeIf(::verify) } }

    /** Counts [steps] in [progress], whose total the caller added, also when there is nothing to download or it fails. */
    fun path(progress: AssetsProgress?, source: () -> InputStream): Path? {
        if (progress == null) return path(source)
        val counted = AtomicInteger()
        fun count(steps: Int) {
            while (counted.get() < steps) {
                counted.incrementAndGet()
                progress.step()
            }
        }
        try {
            return path {
                log(LogLevels.INFO, "Downloading $name (${size / 1_000_000} MB)")
                Counting(source()) { count((it / STEP).toInt().coerceAtMost(steps)) }
            }
        } finally {
            count(steps)
        }
    }

    private class Counting(stream: InputStream, private val read: (Long) -> Unit) : FilterInputStream(stream) {
        private var bytes = 0L

        private fun add(count: Int) {
            if (count <= 0) return
            bytes += count
            read(bytes)
        }

        override fun read() = super.read().also { if (it >= 0) add(1) }
        override fun read(buffer: ByteArray, offset: Int, length: Int) = super.read(buffer, offset, length).also(::add)
    }

    @Synchronized
    fun path(source: () -> InputStream): Path? {
        val file = PathUtil.getAssetsPath(hash, type)
        val cached = optional { verify(file) } ?: return null
        if (cached) return file

        optional {
            Files.createDirectories(file.parent)
            FileAssetsUtil.saveVerified(hash, type, compress = false, storedSize = size, verifyExisting = ::verify, open = source)
        }
        // Another writer may have published the pack even if our download failed.
        return optional { file.takeIf(::verify) }
    }

    private inline fun <T> optional(action: () -> T): T? {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        return try {
            action()
        } catch (error: Exception) {
            if (error is CancellationException || error is InterruptedException || error is ClosedByInterruptException) throw error
            if (error is InterruptedIOException && error !is SocketTimeoutException) throw error
            warn("Failed to download $name, the game runs without it and tries again at the next start, join or pack reload (F3+T): $error")
            null
        }
    }

    private fun warn(message: String) {
        log(if (failures.add(message)) LogLevels.WARN else LogLevels.VERBOSE, message)
    }

    /** Never unlink a bad entry here: a concurrent publisher may already have replaced it. */
    private fun verify(file: Path): Boolean {
        try {
            val attributes = Files.readAttributes(file, BasicFileAttributes::class.java)
            if (!attributes.isRegularFile) throw IOException("Not a regular file: $file")
            if (attributes.size() != size) {
                warn("Size mismatch of $name (expected=$size)")
                return false
            }
            if (!FileAssetsUtil.matchesHash(file, hash, compress = false)) {
                warn("Hash mismatch of $name (expected=$hash)")
                return false
            }
            return true
        } catch (_: NoSuchFileException) {
            return false
        }
    }

    private companion object {
        const val STEP = 64 * 1024
    }
}
