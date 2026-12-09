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

import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.assets.resource.ResourcePackDownload
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.singleplayer.process.DownloadLock
import org.libreblock.terminal.RunConfiguration
import java.io.IOException
import java.io.OutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.time.Duration

class RuntimeInstaller(
    private val root: Path = RunConfiguration.home / "singleplayer",
    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build(),
) {
    fun pumpkin(
        platform: PlatformTarget = PlatformTarget.current() ?: throw UnsupportedOperationException("Singleplayer is not supported on this platform"),
        manifest: RuntimeManifest = RuntimeManifest.PINNED,
    ): Path = install(manifest.pumpkinAsset(platform), "pumpkin", manifest.pumpkin.version, platform.id)

    fun bridge(manifest: RuntimeManifest = RuntimeManifest.PINNED): Path {
        val asset = manifest.viaProxy.assets["universal"] ?: throw IllegalStateException("No ViaProxy jar in the runtime manifest")
        return install(asset, "viaproxy", manifest.viaProxy.version, "universal")
    }

    private fun install(asset: RuntimeAsset, component: String, version: String, platform: String): Path {
        val directory = root / "runtimes" / component / version / platform
        val file = directory / asset.name
        require(file.parent == directory) { "Refusing path traversal in runtime asset name ${asset.name}" }
        val marker = directory / MARKER
        if (isInstalled(file, marker, asset)) return file

        Files.createDirectories(directory)
        DownloadLock.acquire(root / "downloads" / "${asset.sha256}.lock").use {
            if (isInstalled(file, marker, asset)) return file
            link(download(asset), file)
            executable(file)
            Files.writeString(marker, "${asset.sha256}\n${asset.size}\n${System.currentTimeMillis()}\n")
            return file
        }
    }

    private fun download(asset: RuntimeAsset): Path {
        val part = root / "downloads" / "${asset.sha256}.part"
        Files.createDirectories(part.parent)
        var failure: IOException? = null
        try {
            for (attempt in 1..ATTEMPTS) {
                try {
                    Files.newOutputStream(part, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE).use {
                        fetch(URI.create(asset.url), it)
                    }
                    return ResourcePackDownload(asset.size, asset.sha256, FileAssetsTypes.RUNTIME).path { Files.newInputStream(part) }
                        ?: throw RuntimeDownloadException("Verification of ${asset.name} failed")
                } catch (error: HttpStatusException) {
                    failure = error
                    if (!error.transient) throw RuntimeDownloadException("Download of ${asset.url} failed: ${error.message}", error)
                } catch (error: IOException) {
                    failure = error
                }
                if (attempt < ATTEMPTS) Thread.sleep(RETRY_DELAY.toMillis() * attempt)
            }
            throw RuntimeDownloadException("Download of ${asset.url} failed after $ATTEMPTS attempts", failure)
        } finally {
            Files.deleteIfExists(part)
        }
    }

    private fun fetch(uri: URI, output: OutputStream) {
        val response = client.send(HttpRequest.newBuilder(uri).timeout(REQUEST_TIMEOUT).GET().build(), HttpResponse.BodyHandlers.ofInputStream())
        response.body().use {
            if (response.statusCode() != 200) throw HttpStatusException(response.statusCode(), uri)
            it.copyTo(output)
        }
    }

    private fun link(source: Path, target: Path) {
        Files.deleteIfExists(target)
        try {
            Files.createLink(target, source)
        } catch (_: IOException) {
            copy(source, target)
        } catch (_: UnsupportedOperationException) {
            copy(source, target)
        }
    }

    private fun copy(source: Path, target: Path) {
        val part = target.resolveSibling("${target.fileName}.part")
        try {
            Files.copy(source, part, StandardCopyOption.REPLACE_EXISTING)
            Files.move(part, target, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(part)
        }
    }

    private fun executable(file: Path) {
        if (PlatformInfo.OS == OSTypes.WINDOWS) return
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-x---"))
        } catch (_: UnsupportedOperationException) {
        }
    }

    private fun isInstalled(file: Path, marker: Path, asset: RuntimeAsset): Boolean {
        return try {
            Files.isRegularFile(file) && Files.size(file) == asset.size && validMarker(marker, asset)
        } catch (_: IOException) {
            false
        }
    }

    private fun validMarker(marker: Path, asset: RuntimeAsset): Boolean {
        val lines = try {
            Files.readAllLines(marker)
        } catch (_: IOException) {
            return false
        }
        return lines.size >= 2 && lines[0] == asset.sha256 && lines[1] == asset.size.toString()
    }
}

class RuntimeDownloadException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

private class HttpStatusException(val code: Int, uri: URI) : IOException("HTTP $code for $uri") {
    val transient = code == 408 || code == 425 || code == 429 || code in 500..599
}

private const val MARKER = ".ok"
private const val ATTEMPTS = 3
private val RETRY_DELAY = Duration.ofMillis(250)
private val REQUEST_TIMEOUT = Duration.ofMinutes(10)
