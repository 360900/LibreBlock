/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import com.github.luben.zstd.ZstdIOException
import com.github.luben.zstd.ZstdInputStream
import com.github.luben.zstd.ZstdOutputStream
import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.file.FileUtil.mkdirParent
import de.bixilon.kutil.stream.InputStreamUtil.copy
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.util.HashTypes.Companion.hashType
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.*
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ConcurrentHashMap

object FileAssetsUtil {
    private val DOWNLOADS = ConcurrentHashMap<String, CompletableFuture<Unit>>()

    private fun write(temp: File, input: InputStream, compress: Boolean, hash: HashTypes, close: Boolean, store: OutputStream? = null): String {
        val digest = hash.createDigest()
        try {
            FileOutputStream(temp).upgrade(compress).use { output ->
                if (store == null) {
                    input.copy(output, digest = digest, closeIn = false, closeOut = false)
                } else {
                    input.copy(output, store, digest = digest, closeIn = false, closeOut = false)
                }
            }
        } finally {
            if (close) input.close()
        }
        return digest.digest().toHex()
    }

    /**
     * Only publish the temporary file once [write] has accepted its contents and returned the cache key.
     * [verifyExisting] lets a caller repair a bad entry without first deleting a concurrent writer's file.
     */
    private fun save(type: String, verifyExisting: ((Path) -> Boolean)? = null, write: (File) -> String): String {
        val temp = FileUtil.createTempFile()
        try {
            val hash = write(temp)
            val file = PathUtil.getAssetsPath(hash, type).toFile()
            if (file.isDirectory) throw IOException("$file is a folder")
            if (file.exists()) {
                if (verifyExisting == null) {
                    Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Storing of file (type=$type, hash=$hash) was useless! Please check you code to avoid bandwidth usage!" }
                    return hash
                }
                if (verifyExisting(file.toPath())) return hash
            }

            file.mkdirParent()
            store(temp.toPath(), file.toPath())
            return hash
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
    }

    internal fun saveVerified(hash: String, type: String, compress: Boolean, storedSize: Long? = null, verifyExisting: ((Path) -> Boolean)? = null, open: () -> InputStream) {
        val hashType = hash.hashType
        save(type, verifyExisting) { temp ->
            val actual = open().use { write(temp, it, compress, hashType, close = false) }
            if (actual != hash) throw IOException("Hash does not match (type=$type, expected=$hash, hash=$actual)")
            if (storedSize != null && temp.length() != storedSize) throw IOException("Size does not match (type=$type, expected=$storedSize)")
            hash
        }
    }

    /** Puts [temp] at [target] in one step, so readers never see a partial file; a file already stored under the same hash is replaced by identical content. */
    private fun store(temp: Path, target: Path) {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (error: AtomicMoveNotSupportedException) {
            val part = Files.createTempFile(target.parent, target.fileName.toString(), ".part")
            try {
                Files.move(temp, part, StandardCopyOption.REPLACE_EXISTING)
                Files.move(part, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(part)
            }
        } catch (_: FileAlreadyExistsException) {
            // Another writer already stored this hash.
        }
    }

    /** Stores the data of [open] under [hash] unless it is stored already; concurrent calls for one file share a single download and its result. */
    fun download(hash: String, type: String, compress: Boolean = true, lazy: Boolean = true, open: () -> InputStream) {
        if (verify(hash, type, lazy, compress)) return
        val key = "$type/$hash"
        val own = CompletableFuture<Unit>()
        val running = DOWNLOADS.putIfAbsent(key, own)
        if (running != null) {
            try {
                running.join()
            } catch (error: CompletionException) {
                throw error.cause ?: error
            }
            return
        }
        try {
            if (!verify(hash, type, lazy, compress)) {
                saveVerified(hash, type, compress, open = open)
            }
            own.complete(Unit)
        } catch (error: Throwable) {
            own.completeExceptionally(error)
            throw error
        } finally {
            DOWNLOADS.remove(key, own)
        }
    }

    fun save(input: InputStream, type: String, compress: Boolean = true, hash: HashTypes = HashTypes.SHA256, close: Boolean = true): String {
        return save(type) { write(it, input, compress, hash, close) }
    }

    fun read(input: InputStream, type: String, compress: Boolean = true, hash: HashTypes = HashTypes.SHA256, close: Boolean = true): SavedAsset {
        val output = ByteArrayOutputStream()
        val hash = save(type) { write(it, input, compress, hash, close, output) }
        return SavedAsset(hash, output.toByteArray())
    }

    fun verify(hash: String, type: String, lazy: Boolean = true, compress: Boolean = true): Boolean {
        val file = PathUtil.getAssetsPath(hash = hash, type = type).toFile()

        if (!file.isNotEmpty()) return false

        if (lazy) return true

        if (!intact(file.toPath(), hash, compress)) {
            file.delete()
            return false
        }
        return true
    }

    /** Data that can not even be decompressed is damaged too. */
    private fun intact(file: Path, hash: String, compress: Boolean) = try {
        matchesHash(file, hash, compress)
    } catch (_: ZstdIOException) {
        false
    }

    internal fun matchesHash(file: Path, hash: String, compress: Boolean): Boolean {
        val digest = hash.hashType.createDigest()
        Files.newInputStream(file).upgrade(compress).use { it.copy(digest = digest, closeIn = false) }
        return digest.digest().toHex() == hash
    }

    fun read(hash: String, type: String, verify: Boolean = true, compress: Boolean = true): ByteArray {
        val file = PathUtil.getAssetsPath(hash = hash, type = type).toFile()

        if (!file.isNotEmpty()) throw IOException("Invalid file: $file")

        val digest = hash.hashType.createDigest()
        val output = ByteArrayOutputStream(file.length().toInt().coerceAtLeast(32))
        try {
            FileInputStream(file).upgrade(compress).use { it.copy(output, digest = if (verify) digest else null, closeIn = false) }
        } catch (error: ZstdIOException) { // cut off or damaged: the next download stores it again
            file.delete()
            throw error
        }

        val result = digest.digest().toHex()
        if (verify && result != hash) {
            file.delete()
            throw IOException("Hash does not match (type=$type, expected=$hash, hash=$result)")
        }
        return output.toByteArray()
    }

    fun readOrNull(hash: String, type: String, verify: Boolean = true, compress: Boolean = true): ByteArray? {
        val file = PathUtil.getAssetsPath(hash = hash, type = type).toFile()

        if (!file.isNotEmpty()) return null

        val digest = hash.hashType.createDigest()
        val output = ByteArrayOutputStream()
        val damaged = try {
            FileInputStream(file).upgrade(compress).use { it.copy(output, digest = if (verify) digest else null, closeIn = false) }
            verify && digest.digest().toHex() != hash
        } catch (_: ZstdIOException) {
            true
        }

        if (damaged) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Asset stored corrupted, loading it again: (type=$type, hash=$hash)" }
            file.delete()
            return null
        }
        return output.toByteArray()
    }


    fun String.normalizePath(): String {
        var string = this.replace('\\', AssetsOptions.SEPARATOR)
        if (File.separatorChar != AssetsOptions.SEPARATOR) {
            string = string.replace(File.separatorChar, AssetsOptions.SEPARATOR)
        }
        while (string.startsWith(AssetsOptions.SEPARATOR)) {
            string = string.substring(1)
        }

        return string
    }

    fun String.toAssetName(verifyPrefix: Boolean = true, prefix: String = AssetsManager.DEFAULT_ASSETS_PREFIX): ResourceLocation? {
        if (verifyPrefix && !startsWith("$prefix/")) {
            return null
        }
        val split = removePrefix("$prefix/").split("/", limit = 2)
        if (split.size != 2) {
            return null
        }
        return ResourceLocation(split[0], split[1])
    }

    private fun OutputStream.upgrade(compress: Boolean): OutputStream {
        if (compress && AssetsOptions.COMPRESS_ASSETS) {
            return ZstdOutputStream(this)
        }
        return this
    }

    private fun InputStream.upgrade(compress: Boolean): InputStream {
        if (compress && AssetsOptions.COMPRESS_ASSETS) {
            return ZstdInputStream(this)
        }
        return this
    }

    private fun File.isNotEmpty(): Boolean {
        if (!exists() || !isFile) {
            return false
        }
        val size = length()
        if (size <= 0) {
            delete()
            return false
        }
        return true
    }
}
