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

import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Duration

class UpdateChecker(
    private val root: Path = RunConfiguration.home.resolve("singleplayer"),
    private val pumpkinUrl: URI = URI.create(PUMPKIN_RELEASES),
    private val viaProxyUrl: URI = URI.create(VIAPROXY_RELEASES),
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build(),
    private val installer: RuntimeInstaller = RuntimeInstaller(root, http),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    fun check(
        consent: Boolean = false,
        manifest: RuntimeManifest = RuntimeManifest.installed(root),
        platform: PlatformTarget? = PlatformTarget.current(),
        clientProtocol: Int = RuntimeCompatibility.CLIENT_PROTOCOL,
    ): RuntimeUpdates? {
        if (!consent || platform == null) return null

        val previous = load()
        if (previous != null && clock() - previous.checkedAt in 0 until DAY) {
            return previous.manifest?.let { updates(it, manifest, clientProtocol) }
        }

        val pumpkin = release(pumpkinUrl)?.let { pumpkin(it, manifest.pumpkin, platform) }
        val bridge = release(viaProxyUrl)?.let { viaProxy(it, manifest.viaProxy) }
        val candidate = manifest.copy(
            pumpkin = pumpkin ?: manifest.pumpkin,
            viaProxy = bridge ?: manifest.viaProxy,
        )
        val result = updates(candidate, manifest, clientProtocol)
        save(UpdateState(clock(), result?.manifest))
        return result
    }

    fun install(updates: RuntimeUpdates, platform: PlatformTarget? = PlatformTarget.current()): RuntimeManifest {
        require(updates.compatibility.isSupported) { "Refusing to install an incompatible runtime" }
        if (updates.pumpkinChanged) {
            val target = platform ?: throw UnsupportedOperationException("Singleplayer is not supported on this platform")
            installer.pumpkin(target, updates.manifest)
        }
        if (updates.bridgeChanged) installer.bridge(updates.manifest)
        RuntimeManifest.save(updates.manifest, root)
        return updates.manifest
    }

    private fun updates(candidate: RuntimeManifest, current: RuntimeManifest, clientProtocol: Int): RuntimeUpdates? {
        val pumpkin = candidate.pumpkin.version != current.pumpkin.version
        val bridge = candidate.viaProxy.version != current.viaProxy.version
        if (!pumpkin && !bridge) return null
        val compatibility = RuntimeCompatibility.check(clientProtocol, candidate)
        if (!compatibility.isSupported) return null
        return RuntimeUpdates(candidate, compatibility, pumpkin, bridge)
    }

    private fun pumpkin(release: Release, current: RuntimeManifest.Pumpkin, platform: PlatformTarget): RuntimeManifest.Pumpkin? {
        if (!eligible(release)) return null
        val version = version(release) ?: return null
        if (!isNewer(version, current.version)) return null
        val protocol = RuntimeCompatibility.protocol(version.substringAfter('+', "").substringBefore('-')) ?: return null

        val checksums = checksums(release)
        val assets = current.assets.mapNotNull { (platform, pinned) ->
            val asset = release.assets.firstOrNull { it.name == pinned.name } ?: return@mapNotNull null
            runtimeAsset(asset, checksums)?.let { platform to it }
        }.toMap()
        if (platform.id !in assets) return null

        return current.copy(
            version = version,
            protocol = protocol,
            released = released(release),
            assets = assets,
        )
    }

    private fun viaProxy(release: Release, current: RuntimeManifest.ViaProxy): RuntimeManifest.ViaProxy? {
        if (!eligible(release)) return null
        val version = version(release) ?: return null
        if (!isNewer(version, current.version)) return null

        val checksums = checksums(release)
        val jars = release.assets.filter { it.name.startsWith("ViaProxy-") && it.name.endsWith(".jar") }
        val universal = jars.firstOrNull { !it.name.contains("java8") }?.let { runtimeAsset(it, checksums) } ?: return null
        val java8 = jars.firstOrNull { it.name.contains("java8") }?.let { runtimeAsset(it, checksums) }
        val assets = buildMap {
            put("universal", universal)
            java8?.let { put("java8", it) }
        }

        return current.copy(
            version = version,
            maxProtocol = RuntimeCompatibility.bridgeProtocol(version) ?: current.maxProtocol,
            released = released(release),
            assets = assets,
        )
    }

    private fun runtimeAsset(asset: ReleaseAsset, checksums: Map<String, String>): RuntimeAsset? {
        val digest = asset.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            ?: checksums[asset.name]
            ?: return null
        return try {
            RuntimeAsset(asset.name, asset.browserDownloadUrl, asset.size, digest.lowercase())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun checksums(release: Release): Map<String, String> {
        val asset = release.assets.firstOrNull { it.name == "checksums.sha256" } ?: return emptyMap()
        val body = fetch(URI.create(asset.browserDownloadUrl)) ?: return emptyMap()
        return body.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size != 2 || parts[0].length != 64) return@mapNotNull null
            parts[1].removePrefix("*") to parts[0].lowercase()
        }.toMap()
    }

    private fun release(uri: URI): Release? {
        val body = fetch(uri) ?: return null
        return try {
            Jackson.MAPPER.readValue(body, Release::class.java)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetch(uri: URI): String? {
        return try {
            val request = HttpRequest.newBuilder(uri).timeout(REQUEST_TIMEOUT).header("Accept", "application/vnd.github+json").GET().build()
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            response.body().takeIf { response.statusCode() == 200 }
        } catch (_: Exception) {
            null
        }
    }

    private fun eligible(release: Release): Boolean = !release.prerelease && !release.draft && release.tagName.isNotBlank()

    private fun version(release: Release): String? = release.tagName.removePrefix("v").takeIf { it.isNotBlank() }

    private fun released(release: Release): String = release.publishedAt?.substringBefore('T') ?: ""

    private fun isNewer(candidate: String, current: String): Boolean {
        val left = numbers(candidate)
        val right = numbers(current)
        for (index in 0 until maxOf(left.size, right.size)) {
            val a = left.getOrElse(index) { 0 }
            val b = right.getOrElse(index) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun numbers(version: String): List<Long> = Regex("\\d+").findAll(version.removePrefix("v")).map { it.value.toLong() }.toList()

    private fun load(): UpdateState? {
        val file = state
        if (!Files.isRegularFile(file)) return null
        return try {
            Jackson.MAPPER.readValue(file.toFile(), UpdateState::class.java)
        } catch (_: Exception) {
            null
        }
    }

    private fun save(value: UpdateState) {
        val file = state
        try {
            Files.createDirectories(file.parent)
            val part = Files.createTempFile(file.parent, "update", ".tmp")
            try {
                Jackson.MAPPER.writeValue(part.toFile(), value)
                Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(part)
            }
        } catch (_: Exception) {
        }
    }

    private val state: Path get() = root.resolve("runtimes").resolve("update.json")

    companion object {
        const val PUMPKIN_RELEASES = "https://api.github.com/repos/Pumpkin-MC/Pumpkin/releases/latest"
        const val VIAPROXY_RELEASES = "https://api.github.com/repos/ViaVersion/ViaProxy/releases/latest"
        private const val DAY = 24L * 60 * 60 * 1000
        private val REQUEST_TIMEOUT = Duration.ofSeconds(30)
    }
}

data class RuntimeUpdates(
    val manifest: RuntimeManifest,
    val compatibility: Compatibility,
    val pumpkinChanged: Boolean,
    val bridgeChanged: Boolean,
)

data class Release(
    val tagName: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val publishedAt: String? = null,
    val assets: List<ReleaseAsset> = emptyList(),
)

data class ReleaseAsset(
    val name: String = "",
    val browserDownloadUrl: String = "",
    val size: Long = 0,
    val digest: String? = null,
)

data class UpdateState(
    val checkedAt: Long = 0,
    val manifest: RuntimeManifest? = null,
)
