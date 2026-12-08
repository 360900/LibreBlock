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

package org.libreblock.parity

import com.fasterxml.jackson.databind.JsonNode
import org.libreblock.util.json.Jackson
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest

/** A vanilla release resolved via Mojang's version manifest, its server jar cached outside the repo. */
class VanillaVersion(val name: String) {
    val dir: Path = CACHE.resolve(name).also { Files.createDirectories(it) }
    private val json = cached(dir.resolve("version.json")) { manifest()["versions"].firstOrNull { it["id"].asText() == name }?.get("url")?.asText() ?: throw IllegalArgumentException("Unknown version: $name") }
    val javaVersion = json["javaVersion"]?.get("majorVersion")?.asInt() ?: 8
    val jar: Path = server()

    val java: String
        get() {
            val running = Runtime.version().feature()
            if (running >= javaVersion) return Path.of(System.getProperty("java.home"), "bin", "java").toString()
            System.getProperty(JAVA)?.takeIf { it.isNotBlank() }?.let { return it }
            throw IllegalStateException("Minecraft $name needs Java $javaVersion, running $running. Pass -D$JAVA=<path to java $javaVersion+>")
        }

    private fun server(): Path {
        val download = json["downloads"]?.get("server") ?: throw IllegalStateException("$name has no server download")
        val sha1 = download["sha1"].asText()
        val jar = dir.resolve("server.jar")
        if (Files.exists(jar) && Files.newInputStream(jar).use { it.sha1() } == sha1) return jar

        val temp = Files.createTempFile(dir, "server", ".jar")
        try {
            val actual = get(download["url"].asText()).use { input -> DigestInputStream(input, MessageDigest.getInstance("SHA-1")).use { Files.copy(it, temp, StandardCopyOption.REPLACE_EXISTING); it.messageDigest.hex() } }
            check(actual == sha1) { "Server jar sha1 mismatch for $name: expected $sha1, got $actual" }
            Files.move(temp, jar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
        return jar
    }

    companion object {
        const val JAVA = "libreblock.parity.java"
        private const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
        private val HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()

        val CACHE: Path = (System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: Path.of(System.getProperty("user.home"), ".cache"))
            .resolve("libreblock").resolve("parity")

        private fun get(url: String) = HTTP.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofInputStream()).let {
            check(it.statusCode() == 200) { "GET $url: HTTP ${it.statusCode()}" }
            it.body()
        }

        private fun manifest() = get(MANIFEST).use { Jackson.MAPPER.readTree(it) }

        private fun cached(file: Path, url: () -> String): JsonNode {
            if (!Files.exists(file)) {
                val temp = Files.createTempFile(file.parent, file.fileName.toString(), ".tmp")
                get(url()).use { Files.copy(it, temp, StandardCopyOption.REPLACE_EXISTING) }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }
            return Files.newInputStream(file).use { Jackson.MAPPER.readTree(it) }
        }

        private fun java.io.InputStream.sha1() = DigestInputStream(this, MessageDigest.getInstance("SHA-1")).use { it.transferTo(java.io.OutputStream.nullOutputStream()); it.messageDigest.hex() }

        private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
    }
}
