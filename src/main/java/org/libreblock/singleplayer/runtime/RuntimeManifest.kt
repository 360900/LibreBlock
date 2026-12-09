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

import com.fasterxml.jackson.annotation.JsonProperty
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

data class RuntimeManifest(
    val schema: Int,
    val pumpkin: Pumpkin,
    @get:JsonProperty("viaproxy") val viaProxy: ViaProxy,
) {
    data class Pumpkin(
        val version: String,
        val protocol: Int,
        val released: String,
        val assets: Map<String, RuntimeAsset>,
    ) {
        val gameVersion: String get() = version.substringAfter('+', "").substringBefore('-')
    }

    data class ViaProxy(
        val version: String,
        val maxProtocol: Int,
        val released: String,
        val assets: Map<String, RuntimeAsset>,
    )

    fun pumpkinAsset(platform: PlatformTarget): RuntimeAsset = pumpkin.assets[platform.id]
        ?: throw UnsupportedOperationException("No Pumpkin ${pumpkin.version} binary for ${platform.id}")

    companion object {
        private const val RESOURCE = "/assets/libreblock/singleplayer/runtime.json"
        private const val INSTALLED = "manifest.json"

        val PINNED by lazy {
            val stream = RuntimeManifest::class.java.getResourceAsStream(RESOURCE)
                ?: throw IllegalStateException("Missing runtime manifest $RESOURCE")
            Jackson.MAPPER.readValue(stream, RuntimeManifest::class.java)
        }

        fun installed(root: Path = RunConfiguration.home.resolve("singleplayer")): RuntimeManifest {
            val file = root.resolve("runtimes").resolve(INSTALLED)
            if (!Files.isRegularFile(file)) return PINNED
            return try {
                Jackson.MAPPER.readValue(file.toFile(), RuntimeManifest::class.java)
            } catch (_: Exception) {
                PINNED
            }
        }

        fun save(manifest: RuntimeManifest, root: Path = RunConfiguration.home.resolve("singleplayer")) {
            val directory = root.resolve("runtimes")
            Files.createDirectories(directory)
            val part = Files.createTempFile(directory, "manifest", ".tmp")
            try {
                Jackson.MAPPER.writeValue(part.toFile(), manifest)
                val target = directory.resolve(INSTALLED)
                try {
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(part)
            }
        }
    }
}

data class RuntimeAsset(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String,
) {
    init {
        require(name.isNotBlank() && '/' !in name && '\\' !in name && name != "." && name != "..") { "Invalid runtime asset name: $name" }
        require(size > 0) { "Invalid size for runtime asset $name: $size" }
        require(sha256.length == 64 && sha256.all { it in '0'..'9' || it in 'a'..'f' }) { "Invalid sha256 for runtime asset $name: $sha256" }
        val uri = URI.create(url)
        require(uri.scheme == "https" || uri.scheme == "http" && uri.host in LOOPBACK_HOSTS) { "Insecure runtime asset url: $url" }
    }

    companion object {
        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "[::1]")
    }
}
