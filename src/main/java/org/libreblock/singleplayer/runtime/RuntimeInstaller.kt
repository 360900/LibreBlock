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

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.assets.util.HashTypes
import org.libreblock.data.language.OwnText
import org.libreblock.singleplayer.process.DownloadLock
import org.libreblock.singleplayer.runtime.RuntimeTasks.async
import org.libreblock.singleplayer.runtime.RuntimeTasks.await
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.DiskSpaceFailure
import org.libreblock.singleplayer.SingleplayerDiskSpaceException
import org.libreblock.terminal.RunConfiguration
import java.io.IOException
import java.io.OutputStream
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.util.concurrent.TimeUnit

data class InstalledRuntime(
    val manifest: RuntimeManifest,
    val server: Path,
    val unpacked: Path,
    val libraries: List<InstalledLibrary>,
    val mods: List<Path>,
)

/** A launch classpath entry: the shared [file] and its [path] below a world's `libraries/`. */
data class InstalledLibrary(
    val path: String,
    val file: Path,
)

fun interface ServerUnpacker {
    /** Lets the server jar unpack its libraries and the game into `libraries/` and `versions/` of [target]. */
    fun unpack(server: Path, target: Path)
}

class RuntimeInstaller(
    private val root: Path = RunConfiguration.home / "singleplayer",
    private val http: RuntimeHttp = RuntimeHttp(),
    private val unpacker: ServerUnpacker = BundledServerUnpacker,
) {
    /** Checks or downloads every file at once; the server unpacks while the libraries and mods download. */
    fun install(manifest: RuntimeManifest, report: (OwnText) -> Unit = {}): InstalledRuntime {
        val progress: (OwnText) -> Unit = { synchronized(report) { report(it) } }
        val server = async { install(manifest.server, "server", manifest.gameVersion, progress).let { it to unpack(it, manifest, progress) } }
        val libraries = manifest.fabric.libraries.map { async { InstalledLibrary(it.path, install(it.file, root / "runtimes" / LIBRARIES / it.path.substringBeforeLast('/'), progress)) } }
        val mods = manifest.mods.map { async { install(it.file, it.project, it.version, progress) } }
        RuntimeTasks.settle(listOf(server) + libraries + mods)
        val (jar, unpacked) = server.await()
        return InstalledRuntime(manifest, jar, unpacked, libraries.map { it.await() }, mods.map { it.await() })
    }

    /** Unpacks the server once into the shared runtime folder; worlds hard-link its files. */
    fun unpack(server: Path, manifest: RuntimeManifest, progress: (OwnText) -> Unit = {}): Path {
        val directory = root / "runtimes" / "server" / directoryName(manifest.gameVersion) / UNPACKED
        val marker = directory / ".complete"
        val expected = manifest.server.hash ?: digest(server, HashTypes.SHA256)
        if (unpacked(marker, expected)) return directory
        Files.createDirectories(directory.parent)
        DownloadLock.acquire(directory.resolveSibling(".$UNPACKED.lock")).use {
            if (unpacked(marker, expected)) return directory
            progress(OwnText("singleplayer.progress.unpacking"))
            directory.toFile().deleteRecursively()
            Files.createDirectories(directory)
            try {
                unpacker.unpack(server, directory)
                if (!Files.isDirectory(directory / LIBRARIES) || !Files.isDirectory(directory / "versions")) throw RuntimeVerificationException(OwnText("singleplayer.error.unpack.libraries"))
                Files.writeString(marker, expected)
            } catch (error: Throwable) {
                // a full disk stops it half way; the log stays
                directory.toFile().listFiles()?.forEach { if (it.name != UNPACK_LOG) it.deleteRecursively() }
                throw error
            }
        }
        return directory
    }

    private fun unpacked(marker: Path, expected: String) = try {
        Files.readString(marker).trim() == expected
    } catch (_: IOException) {
        false
    }

    fun install(asset: RuntimeAsset, component: String, version: String, progress: (OwnText) -> Unit = {}): Path = install(asset, root / "runtimes" / directoryName(component) / directoryName(version), progress)

    fun install(asset: RuntimeAsset, directory: Path, progress: (OwnText) -> Unit = {}): Path {
        val file = directory / asset.name
        if (verified(file, asset)) return file

        Files.createDirectories(directory)
        DownloadLock.acquire(directory / ".${asset.name}.lock").use {
            if (verified(file, asset)) return file
            Files.deleteIfExists(file)
            Files.deleteIfExists(marker(file))
            progress(OwnText("singleplayer.progress.downloading", asset.name))
            val part = directory / "${asset.name}.part"
            try {
                val digest = http.download(URI.create(asset.url), part, asset.hashType ?: HashTypes.SHA256) { verify(asset, part, it) }
                if (asset.hash == null) Files.writeString(marker(file), digest)
                move(part, file)
                return file
            } finally {
                Files.deleteIfExists(part)
            }
        }
    }

    private fun verify(asset: RuntimeAsset, part: Path, digest: String) {
        if (asset.size >= 0 && Files.size(part) != asset.size) throw RuntimeVerificationException(OwnText("singleplayer.error.download.size", asset.name, Files.size(part).toString(), asset.size.toString()))
        if (asset.hash != null && digest != asset.hash) throw RuntimeVerificationException(OwnText("singleplayer.error.download.hash", asset.hashType!!.digestName, asset.name, digest, asset.hash))
    }

    private fun verified(file: Path, asset: RuntimeAsset): Boolean = try {
        val expected = asset.hash ?: Files.readString(marker(file)).trim()
        Files.isRegularFile(file) && (asset.size < 0 || Files.size(file) == asset.size) && digest(file, asset.hashType ?: HashTypes.SHA256) == expected
    } catch (_: IOException) {
        false
    }

    private fun move(source: Path, target: Path) {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun marker(file: Path): Path = file.resolveSibling("${file.fileName}.sha256")

    companion object {
        const val LIBRARIES = "libraries"
        private const val UNPACKED = "unpacked"
        internal const val UNPACK_LOG = "unpack.log"
        private val INVALID = Regex("[^A-Za-z0-9._+-]")

        fun directoryName(value: String): String = value.replace(INVALID, "_").takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: "_"

        fun digest(file: Path, type: HashTypes): String {
            val digest = type.createDigest()
            DigestInputStream(Files.newInputStream(file), digest).use { it.transferTo(OutputStream.nullOutputStream()) }
            return digest.digest().toHex()
        }
    }
}

object BundledServerUnpacker : ServerUnpacker {
    private const val TIMEOUT_MINUTES = 5L

    override fun unpack(server: Path, target: Path) {
        val process = ProcessBuilder(FabricServer.java().toString(), "-Xmx512M", "-jar", server.toAbsolutePath().toString(), "--help")
            .directory(target.toFile())
            .redirectErrorStream(true)
            .redirectOutput((target / RuntimeInstaller.UNPACK_LOG).toFile())
            .start()
        // The client may exit while the server unpacks; an incomplete folder is unpacked again.
        val hook = Thread({ process.destroyForcibly().waitFor() }, "server-unpack-shutdown")
        try {
            Runtime.getRuntime().addShutdownHook(hook)
        } catch (error: IllegalStateException) {
            process.destroyForcibly()
            throw error
        }
        try {
            if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) throw RuntimeVerificationException(OwnText("singleplayer.error.unpack.timeout", TIMEOUT_MINUTES.toString()))
        } finally {
            if (process.isAlive) process.destroyForcibly()
            try {
                Runtime.getRuntime().removeShutdownHook(hook)
            } catch (_: IllegalStateException) {
            }
        }
        if (process.exitValue() != 0) {
            if (Files.lines(target / RuntimeInstaller.UNPACK_LOG).use { lines -> lines.anyMatch(DiskSpaceFailure::inLog) }) throw SingleplayerDiskSpaceException()
            throw RuntimeVerificationException(OwnText("singleplayer.error.unpack.exit", process.exitValue().toString()))
        }
    }
}
