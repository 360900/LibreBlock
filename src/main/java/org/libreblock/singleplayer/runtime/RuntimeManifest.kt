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

import com.fasterxml.jackson.annotation.JsonIgnore
import org.libreblock.assets.util.HashTypes
import org.libreblock.assets.util.HashTypes.Companion.hashType
import org.libreblock.util.json.Jackson
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

data class RuntimeManifest(
    val schema: Int = SCHEMA,
    val gameVersion: String,
    val java: Int,
    val server: RuntimeAsset,
    val fabric: Fabric,
    val mods: List<Mod> = emptyList(),
    val missing: List<String> = emptyList(),
    val checked: Long = 0,
) {
    data class Fabric(
        val loader: String,
        val mainClass: String,
        val jvm: List<String> = emptyList(),
        val libraries: List<Library> = emptyList(),
    )

    /** A library of the launch classpath at its maven [path] below `libraries/`. */
    data class Library(
        val name: String,
        val path: String,
        val file: RuntimeAsset,
    ) {
        init {
            require(path.split('/').none { it.isEmpty() || it == "." || it == ".." } && '\\' !in path) { "Invalid library path: $path" }
        }
    }

    data class Mod(
        val project: String,
        val version: String,
        val file: RuntimeAsset,
        val id: String = project,
    )

    @get:JsonIgnore
    val serverVersion: String get() = "$gameVersion+fabric.${fabric.loader}"

    companion object {
        const val SCHEMA = 3
        private const val FILE = "manifest.json"

        fun load(root: Path, gameVersion: String): RuntimeManifest? {
            val file = root.resolve("runtimes").resolve(FILE)
            if (!Files.isRegularFile(file)) return null
            return try {
                Jackson.MAPPER.readValue(file.toFile(), RuntimeManifest::class.java).takeIf { it.schema == SCHEMA && it.gameVersion == gameVersion }
            } catch (_: Exception) {
                null
            }
        }

        fun save(manifest: RuntimeManifest, root: Path) {
            val directory = root.resolve("runtimes")
            Files.createDirectories(directory)
            val part = Files.createTempFile(directory, "manifest", ".tmp")
            try {
                Jackson.MAPPER.writeValue(part.toFile(), manifest)
                val target = directory.resolve(FILE)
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
    val hash: String? = null,
    val size: Long = -1,
) {
    init {
        require(name.isNotBlank() && '/' !in name && '\\' !in name && name != "." && name != "..") { "Invalid runtime asset name: $name" }
        require(hash == null || hash.all { it in '0'..'9' || it in 'a'..'f' } && HashTypes.entries.any { it.length == hash.length }) { "Invalid hash for runtime asset $name: $hash" }
        val uri = URI.create(url)
        require(uri.scheme == "https" || uri.scheme == "http" && uri.host in LOOPBACK_HOSTS) { "Insecure runtime asset url: $url" }
    }

    @get:JsonIgnore
    val hashType: HashTypes? get() = hash?.hashType

    companion object {
        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "[::1]")
    }
}
