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

package org.libreblock.assets.pack.server

import org.libreblock.config.KeptFiles
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.io.InputStream
import java.net.IDN
import java.net.ProxySelector
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import java.util.Locale
import java.util.UUID
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow

/** Progress of one batch (shown as a toast by the game) */
interface DownloadProgress {
    fun title(key: String, vararg args: Any) = Unit
    fun message(key: String?, vararg args: Any) = Unit
    fun size(bytes: Long) = Unit
    fun hide() = Unit
}

/** A translation key with its arguments */
data class ToastText(val key: String, val args: List<Any>)

/** The progress toast of one batch (data/resource-packs rule 76): [show] gets the title and message whenever one of them changes, [hide] removes the toast */
class ToastProgress(private val show: (ToastText, ToastText?) -> Unit, private val hide: () -> Unit) : DownloadProgress {
    private var title: ToastText? = null
    private var message: ToastText? = null

    override fun title(key: String, vararg args: Any) = update(ToastText(key, args.toList()), message)
    override fun message(key: String?, vararg args: Any) = update(title, key?.let { ToastText(it, args.toList()) })
    override fun hide() = hide.invoke()

    private fun update(title: ToastText?, message: ToastText?) {
        if (title == this.title && message == this.message) return
        this.title = title
        this.message = message
        show(title ?: return, message)
    }
}

class DownloadFailedException(message: String) : IOException(message)

object ServerPackDownload {
    const val SIZE_LIMIT = 262144000L
    const val BUFFER = 8196
    const val CACHE_LIMIT = 20
    const val PACK_FORMAT = "104.0"
    private val HASH = Regex("[0-9a-fA-F]{40}")

    fun hash(hash: String?): String? = hash?.takeIf { HASH.matches(it) }?.lowercase(Locale.ROOT)

    @Suppress("DEPRECATION")
    fun validUrl(url: String): URL? = try {
        URL(url).takeIf { it.protocol == "http" || it.protocol == "https" }
    } catch (error: Exception) {
        null
    }

    /**
     * The request URI; characters a URI does not allow are quoted, valid escapes are kept and a non-ASCII host name is converted to ASCII.
     * A host no request can be sent to is a [DownloadFailedException].
     */
    fun uri(url: URL): URI {
        val direct = try {
            url.toURI()
        } catch (_: URISyntaxException) {
            null
        }
        if (direct?.host != null) return direct
        val result = StringBuilder(url.protocol).append("://")
        url.userInfo?.let { result.append(quote(it, USER_INFO)).append('@') }
        result.append(host(url.host))
        if (url.port >= 0) result.append(':').append(url.port)
        result.append(quote(url.path, PATH))
        url.query?.let { result.append('?').append(quote(it, QUERY)) }
        url.ref?.let { result.append('#').append(quote(it, QUERY)) }
        val uri = try {
            URI(result.toString())
        } catch (error: URISyntaxException) {
            throw DownloadFailedException("Invalid request URI $url: ${error.reason}")
        }
        if (uri.host == null) throw DownloadFailedException("Invalid host in $url")
        return uri
    }

    /** [host] as a URI host: an IPv6 literal as it is, a name converted to ASCII */
    private fun host(host: String): String {
        if (host.startsWith('[')) return host
        return try {
            IDN.toASCII(host, IDN.ALLOW_UNASSIGNED)
        } catch (error: IllegalArgumentException) {
            throw DownloadFailedException("Invalid host $host: ${error.message}")
        }
    }

    private const val SUB_DELIMITERS = "!$&'()*+,;="
    private const val USER_INFO = "-._~$SUB_DELIMITERS:"
    private const val PATH = "$USER_INFO@/"
    private const val QUERY = "$PATH?"

    private fun Char.isHex() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    /** Quotes every character of [text] that is neither alphanumeric ASCII, in [allowed] nor part of a valid `%` escape */
    private fun quote(text: String, allowed: String): String {
        val result = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when {
                char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in allowed -> result.append(char)
                char == '%' && index + 2 < text.length && text[index + 1].isHex() && text[index + 2].isHex() -> result.append(char)
                else -> {
                    val end = if (char.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) index + 2 else index + 1
                    for (byte in text.substring(index, end).toByteArray(Charsets.UTF_8)) result.append('%').append(String.format(Locale.ROOT, "%02X", byte.toInt() and 0xFF))
                    index = end
                    continue
                }
            }
            index++
        }
        return result.toString()
    }

    fun headers(name: String, uuid: UUID, version: String, versionId: String) = linkedMapOf(
        "X-Minecraft-Username" to name,
        "X-Minecraft-UUID" to uuid.toString().replace("-", ""),
        "X-Minecraft-Version" to version,
        "X-Minecraft-Version-ID" to versionId,
        "X-Minecraft-Pack-Format" to PACK_FORMAT,
        "User-Agent" to "Minecraft Java/$version",
    )

    fun readableSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val exponent = floor(ln(bytes.toDouble()) / ln(1024.0)).toInt()
        return String.format(Locale.ROOT, "%.1f %sB", bytes / 1024.0.pow(exponent), "KMGTPE"[exponent - 1])
    }

    fun percent(bytes: Long, length: Long) = bytes * 100 / length

    fun sha1(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-1")
        Files.newInputStream(file).use { stream ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    /** Copies [input] into [target], enforcing the size limit and reporting progress */
    fun copy(input: InputStream, target: Path, length: Long?, progress: DownloadProgress) {
        fun report(bytes: Long) {
            if (length != null) progress.message("download.pack.progress.percent", percent(bytes, length)) else progress.message("download.pack.progress.bytes", readableSize(bytes))
        }
        length?.let(progress::size)
        report(0)
        if (length != null && length > SIZE_LIMIT) throw DownloadFailedException("Declared size $length above limit $SIZE_LIMIT")
        Files.newOutputStream(target, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE).use { output ->
            val buffer = ByteArray(BUFFER)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > SIZE_LIMIT) throw DownloadFailedException("Download above limit $SIZE_LIMIT")
                output.write(buffer, 0, read)
                report(total)
            }
        }
    }

    /** Deletes the oldest cached files until at most [CACHE_LIMIT] files remain in subfolders */
    fun vacuum(downloads: Path) {
        if (!downloads.isDirectory()) return
        class Entry(val file: Path, val time: FileTime, var rank: Int = 0)
        val files = ArrayList<Entry>()
        Files.list(downloads).use { folders ->
            for (folder in folders.toList()) {
                if (!folder.isDirectory()) continue
                Files.list(folder).use { stream -> stream.filter { it.isRegularFile() }.forEach { files += Entry(it, Files.getLastModifiedTime(it)) } }
            }
        }
        if (files.size <= CACHE_LIMIT) return
        files.sortByDescending { it.time }
        val seen = HashMap<Path, Int>()
        for (entry in files) {
            val parent = entry.file.parent
            entry.rank = seen.getOrDefault(parent, 0)
            seen[parent] = entry.rank + 1
        }
        files.reverse()
        files.sortByDescending { it.rank }
        for (entry in files.subList(0, files.size - CACHE_LIMIT)) {
            try {
                Files.delete(entry.file)
                if (entry.rank == 0) Files.newDirectoryStream(entry.file.parent).use { if (!it.iterator().hasNext()) Files.delete(entry.file.parent) }
            } catch (error: IOException) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not delete cached pack ${entry.file}: $error" }
            }
        }
    }
}

/** Downloads server packs into `downloads/<uuid>/`, one batch at a time */
class ServerPackDownloader(
    private val downloads: Path,
    private val headers: () -> Map<String, String>,
    private val progress: () -> DownloadProgress = { object : DownloadProgress {} },
    private val fetch: (URL, Map<String, String>) -> Pair<InputStream, Long?> = ::httpFetch,
) : ServerPackDownloads {
    private val worker = ProfilingSources.newSingleThreadExecutor("ServerPackDownloader") { Thread(it, "ServerPackDownloader").apply { isDaemon = true } }

    private class Running(val thread: Thread, val current: () -> Boolean)

    private val lock = Any()
    private var running: Running? = null

    private class Cancelled : Exception(null, null, false, false)

    /** Stops the batch at its next step once it is no longer [current] */
    private class Fenced(private val progress: DownloadProgress, private val current: () -> Boolean) : DownloadProgress {
        private fun check() {
            if (!current()) throw Cancelled()
        }

        override fun title(key: String, vararg args: Any) { check(); progress.title(key, *args) }
        override fun message(key: String?, vararg args: Any) { check(); progress.message(key, *args) }
        override fun size(bytes: Long) { check(); progress.size(bytes) }
        override fun hide() { check(); progress.hide() }
    }

    override fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit) {
        // The headers and progress of the requesting connection, not of the one bound when the worker gets to it.
        val headers = headers()
        val progress = progress()
        worker.execute {
            synchronized(lock) { running = Running(Thread.currentThread(), current) }
            val result = try {
                if (!current()) return@execute
                downloadBatch(requests, progress, headers, current)
            } finally {
                synchronized(lock) {
                    running = null
                    Thread.interrupted()
                }
            }
            if (current()) callback(result)
        }
    }

    override fun cancel() = synchronized(lock) {
        running?.takeIf { !it.current() }?.thread?.interrupt() ?: Unit
    }

    fun downloadBatch(requests: List<DownloadRequest>, progress: DownloadProgress = progress(), headers: Map<String, String> = headers(), current: () -> Boolean = { true }): BatchResult {
        val fenced = Fenced(progress, current)
        val files = HashMap<UUID, Path>()
        val failed = HashSet<UUID>()
        try {
            for ((index, request) in requests.withIndex()) {
                fenced.title("download.pack.title", index + 1, requests.size)
                try {
                    files[request.id] = download(request, fenced, headers)
                } catch (error: Cancelled) {
                    throw error
                } catch (error: Exception) {
                    if (!current()) throw Cancelled()
                    Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Failed to download server pack ${request.id} from ${request.url}: $error" }
                    failed += request.id
                    log(request, null, "download_failed")
                }
            }
            if (failed.isEmpty()) fenced.hide() else {
                fenced.title("download.pack.failed", failed.size, requests.size)
                fenced.message(null)
            }
        } catch (_: Cancelled) {
            return BatchResult(emptyMap(), emptySet())
        }
        return BatchResult(files, failed)
    }

    fun download(request: DownloadRequest, progress: DownloadProgress, headers: Map<String, String> = headers()): Path {
        val folder = downloads.resolve(request.id.toString())
        Files.createDirectories(folder)
        val hash = request.hash
        val target: Path
        if (hash != null) {
            target = folder.resolve(hash)
            if (target.isRegularFile() && ServerPackDownload.sha1(target) == hash) {
                Files.setLastModifiedTime(target, FileTime.from(Instant.now()))
                log(request, target, null)
                return target
            }
            Files.deleteIfExists(target)
            val (input, length) = fetch(request.url, headers)
            input.use { ServerPackDownload.copy(it, target, length, progress) }
            val actual = ServerPackDownload.sha1(target)
            if (actual != hash) throw DownloadFailedException("Hash mismatch: expected $hash, got $actual")
        } else {
            val temporary = Files.createTempFile(folder, "download", ".tmp")
            try {
                val (input, length) = fetch(request.url, headers)
                input.use { ServerPackDownload.copy(it, temporary, length, progress) }
                val actual = ServerPackDownload.sha1(temporary)
                target = folder.resolve(actual)
                if (target.isRegularFile() && ServerPackDownload.sha1(target) == actual) {
                    Files.setLastModifiedTime(target, FileTime.from(Instant.now()))
                } else {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(temporary)
            }
        }
        log(request, target, null)
        return target
    }

    private fun log(request: DownloadRequest, file: Path?, error: String?) {
        val entry = linkedMapOf<String, Any>("id" to request.id.toString(), "url" to request.url.toString(), "time" to Instant.now().toString())
        request.hash?.let { entry["hash"] = it }
        if (file != null) {
            val size = try {
                Files.size(file)
            } catch (exception: IOException) {
                null
            }
            if (size == null) entry["error"] = "no_access" else entry["file"] = linkedMapOf("name" to downloads.relativize(file).toString(), "size" to size)
        } else {
            entry["error"] = error ?: "download_failed"
        }
        try {
            Files.createDirectories(downloads)
            KeptFiles.privateStream(downloads.resolve("log.json"), append = true).use { it.write((Jackson.MAPPER.writeValueAsString(entry) + "\n").toByteArray()) }
        } catch (exception: IOException) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not write download log: $exception" }
        }
    }

    companion object {
        private val CLIENT by lazy { HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).proxy(ProxySelector.getDefault()).build() }

        fun httpFetch(url: URL, headers: Map<String, String>): Pair<InputStream, Long?> {
            val request = HttpRequest.newBuilder(ServerPackDownload.uri(url)).GET()
            for ((key, value) in headers) {
                if (key == "User-Agent") request.setHeader(key, value) else request.header(key, value)
            }
            val response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofInputStream())
            if (response.statusCode() != 200) {
                response.body().close()
                throw DownloadFailedException("HTTP ${response.statusCode()}")
            }
            val length = response.headers().firstValueAsLong("Content-Length").let { if (it.isPresent) it.asLong else null }
            return Pair(response.body(), length)
        }
    }
}
