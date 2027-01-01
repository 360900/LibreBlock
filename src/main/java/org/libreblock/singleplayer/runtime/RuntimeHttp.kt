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
import org.libreblock.assets.util.HashTypes
import org.libreblock.data.language.OwnText
import org.libreblock.data.language.OwnTextError
import org.libreblock.singleplayer.DiskSpaceFailure
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.channels.UnresolvedAddressException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.DigestOutputStream
import java.time.Duration

class RuntimeHttp(
    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build(),
    private val attempts: Int = 3,
    private val retryDelay: Duration = Duration.ofMillis(500),
) {
    fun text(uri: URI, sha1: String? = null): String = retrying(uri) {
        val body = send(uri, HttpResponse.BodyHandlers.ofByteArray(), TEXT_TIMEOUT)
        if (sha1 != null) {
            val actual = HashTypes.SHA1.createDigest().digest(body).toHex()
            if (actual != sha1) throw RuntimeVerificationException(OwnText("singleplayer.error.download.hash", "SHA-1", uri.toString(), actual, sha1))
        }
        String(body, Charsets.UTF_8)
    }

    fun download(uri: URI, target: Path, hash: HashTypes, verify: (String) -> Unit): String = retrying(uri) {
        try {
            val digest = hash.createDigest()
            send(uri, HttpResponse.BodyHandlers.ofInputStream(), FILE_TIMEOUT).use { input ->
                DigestOutputStream(Files.newOutputStream(target, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE), digest).use { input.copyTo(it) }
            }
            digest.digest().toHex().also(verify)
        } catch (error: Throwable) {
            try {
                Files.deleteIfExists(target)
            } catch (cleanup: IOException) {
                error.addSuppressed(cleanup)
            }
            throw error
        }
    }

    private fun <T> send(uri: URI, handler: HttpResponse.BodyHandler<T>, timeout: Duration): T {
        val request = HttpRequest.newBuilder(uri).timeout(timeout).header("User-Agent", USER_AGENT).GET().build()
        val response = client.send(request, handler)
        if (response.statusCode() != 200) {
            (response.body() as? AutoCloseable)?.close()
            throw HttpStatusException(response.statusCode(), uri)
        }
        return response.body()
    }

    private fun <T> retrying(uri: URI, block: () -> T): T {
        var failure: IOException? = null
        for (attempt in 1..attempts) {
            try {
                return block()
            } catch (error: HttpStatusException) {
                if (!error.transient) throw RuntimeDownloadException(OwnText("singleplayer.error.download.failed", uri.toString(), error.message), error)
                failure = error
            } catch (error: IOException) {
                if (DiskSpaceFailure.causedBy(error)) throw error
                failure = error
            }
            if (attempt < attempts) Thread.sleep(retryDelay.toMillis() * attempt)
        }
        throw RuntimeDownloadException(OwnText("singleplayer.error.download.gave_up", uri.toString(), attempts, failure?.let { reason(uri, it) }), failure)
    }

    /** The HTTP client gives most of its connection errors no message. */
    internal fun reason(uri: URI, error: IOException): OwnText {
        val causes = generateSequence<Throwable>(error) { it.cause }
        if (causes.any { it is UnresolvedAddressException }) return OwnText("singleplayer.error.download.unknown_host", uri.host)
        return causes.firstNotNullOfOrNull(OwnText::of) ?: OwnText.plain(causes.last().javaClass.simpleName)
    }

    companion object {
        const val USER_AGENT = "LibreBlock (singleplayer runtime)"
        private val TEXT_TIMEOUT = Duration.ofSeconds(30)
        private val FILE_TIMEOUT = Duration.ofMinutes(10)
    }
}

class RuntimeDownloadException(override val text: OwnText, cause: Throwable? = null) : RuntimeException(text.english, cause), OwnTextError

class RuntimeVerificationException(override val text: OwnText) : IOException(text.english), OwnTextError

class HttpStatusException(val code: Int, uri: URI) : IOException("HTTP $code for $uri") {
    val transient = code == 408 || code == 425 || code == 429 || code in 500..599
}
