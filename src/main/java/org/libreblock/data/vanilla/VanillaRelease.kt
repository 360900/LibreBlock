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

package org.libreblock.data.vanilla

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest

/** A release from Mojang's version manifest. Its files are downloaded on first use, verified and cached in [dir]. */
class VanillaRelease(val name: String, val dir: Path = AssetsOptions.path / "vanilla" / name) {
    val json: JsonNode by lazy { cached(dir / "version.json") { manifest()["versions"].firstOrNull { it["id"].asText() == name }?.get("url")?.asText() ?: throw IllegalArgumentException("Unknown release: $name") } }
    val javaVersion: Int get() = json["javaVersion"]?.get("majorVersion")?.asInt() ?: 8

    /** The dedicated server, which also contains the data generator. */
    val server: Path by lazy { download("server") }
    val data: VanillaData by lazy { VanillaData(this) }

    /** This runtime's java, if it can run the release. */
    val java: String
        get() {
            val running = Runtime.version().feature()
            check(running >= javaVersion) { "Minecraft $name needs Java $javaVersion, running $running" }
            return (Path.of(System.getProperty("java.home")) / "bin" / "java").toString()
        }

    private fun download(type: String): Path {
        val download = json["downloads"]?.get(type) ?: throw IllegalStateException("$name has no $type download")
        val sha1 = download["sha1"].asText()
        val file = dir / "$type.jar"
        if (Files.exists(file) && Files.newInputStream(file).use { it.sha1() } == sha1) return file

        Log.log(LogMessageType.ASSETS, LogLevels.INFO) { "Downloading $name $type" }
        val temp = Files.createTempFile(dir, type, ".jar")
        try {
            val actual = get(download["url"].asText()).use { DigestInputStream(it, MessageDigest.getInstance("SHA-1")).use { input -> Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING); input.messageDigest.hex() } }
            check(actual == sha1) { "$name $type sha1 mismatch: expected $sha1, got $actual" }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
        return file
    }

    private fun cached(file: Path, url: () -> String): JsonNode {
        if (!Files.exists(file)) {
            Files.createDirectories(file.parent)
            val temp = Files.createTempFile(file.parent, file.fileName.toString(), ".tmp")
            try {
                get(url()).use { Files.copy(it, temp, StandardCopyOption.REPLACE_EXISTING) }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(temp)
            }
        }
        return Files.newInputStream(file).use { Jackson.MAPPER.readTree(it) }
    }

    private companion object {
        const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
        val HTTP: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()

        fun get(url: String): InputStream = HTTP.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofInputStream()).let {
            check(it.statusCode() == 200) { "GET $url: HTTP ${it.statusCode()}" }
            it.body()
        }

        fun manifest(): JsonNode = get(MANIFEST).use { Jackson.MAPPER.readTree(it) }

        fun InputStream.sha1() = DigestInputStream(this, MessageDigest.getInstance("SHA-1")).use { it.transferTo(OutputStream.nullOutputStream()); it.messageDigest.hex() }

        fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
    }
}
