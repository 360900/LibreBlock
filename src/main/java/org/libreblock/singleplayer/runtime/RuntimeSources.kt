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

import com.fasterxml.jackson.databind.JsonNode
import org.libreblock.data.language.OwnText
import org.libreblock.util.json.Jackson
import java.net.URI
import java.net.URLEncoder
import java.time.Instant

data class ServerRelease(
    val version: String,
    val server: RuntimeAsset,
    val java: Int,
)

object GameServerSource {
    const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

    fun version(manifest: String, version: String): RuntimeAsset {
        val entry = Jackson.MAPPER.readTree(manifest)["versions"]?.firstOrNull { it.text("id") == version }
            ?: throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.no_version", version))
        return RuntimeAsset("$version.json", entry.field("url"), entry.field("sha1"))
    }

    fun release(json: String): ServerRelease {
        val node = Jackson.MAPPER.readTree(json)
        val server = node["downloads"]?.get("server") ?: throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.no_server", node.text("id")))
        val java = node["javaVersion"]?.get("majorVersion")?.takeIf { it.canConvertToInt() }?.asInt()
            ?: throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.no_java", node.text("id")))
        return ServerRelease(
            version = node.field("id"),
            server = RuntimeAsset("server.jar", server.field("url"), server.field("sha1"), server["size"]?.asLong() ?: -1),
            java = java,
        )
    }
}

object FabricSource {
    const val META = "https://meta.fabricmc.net"
    private val HASHES = listOf("sha512", "sha256", "sha1")

    fun loaders(meta: String, game: String): URI = URI.create("$meta/v2/versions/loader/${encode(game)}")

    fun profile(meta: String, game: String, loader: String): URI = URI.create("$meta/v2/versions/loader/${encode(game)}/${encode(loader)}/server/json")

    fun newestLoader(json: String): String? = Jackson.MAPPER.readTree(json).firstOrNull { it["loader"]?.get("stable")?.asBoolean() == true }?.get("loader")?.text("version")

    /** The server launch profile: main class, JVM options and the libraries with the hashes the meta publishes, if any. */
    fun profile(json: String, loader: String): RuntimeManifest.Fabric {
        val node = Jackson.MAPPER.readTree(json)
        val libraries = node["libraries"]?.map(::library) ?: throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.no_libraries"))
        val jvm = node["arguments"]?.get("jvm")?.mapNotNull { it.takeIf(JsonNode::isTextual)?.asText() } ?: emptyList()
        return RuntimeManifest.Fabric(loader, node.field("mainClass"), jvm, libraries)
    }

    private fun library(node: JsonNode): RuntimeManifest.Library {
        val name = node.field("name")
        val parts = name.split(':')
        if (parts.size !in 3..4 || parts.any { it.isEmpty() || '/' in it || '\\' in it || it == "." || it == ".." }) throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.library_name", name))
        val (group, artifact, version) = parts
        val file = "$artifact-$version${parts.getOrNull(3)?.let { "-$it" } ?: ""}.jar"
        val path = "${group.replace('.', '/')}/$artifact/$version/$file"
        val hash = HASHES.firstNotNullOfOrNull { node.text(it)?.lowercase() }
        val asset = try {
            RuntimeAsset(file, node.field("url").trimEnd('/') + "/" + path, hash, node["size"]?.takeIf { it.canConvertToLong() }?.asLong() ?: -1)
        } catch (error: IllegalArgumentException) {
            throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.library", name, error.message))
        }
        return RuntimeManifest.Library(name, path, asset)
    }
}

data class ModrinthVersion(
    val id: String,
    val project: String,
    val number: String,
    val published: Instant,
    val file: RuntimeAsset,
    val dependencies: List<Dependency>,
) {
    data class Dependency(val project: String?, val version: String?)
}

object ModrinthSource {
    const val API = "https://api.modrinth.com/v2"
    const val LOADER = "fabric"

    fun versions(api: String, project: String, game: String): URI {
        val loaders = encode("[\"$LOADER\"]")
        val games = encode("[\"$game\"]")
        return URI.create("$api/project/${encode(project)}/version?loaders=$loaders&game_versions=$games")
    }

    fun version(api: String, id: String): URI = URI.create("$api/version/${encode(id)}")

    fun select(json: String, game: String): ModrinthVersion? = Jackson.MAPPER.readTree(json)
        .filter { it.text("version_type") == "release" && it.text("status").let { status -> status == null || status == "listed" } }
        .filter { LOADER in it.strings("loaders") && game in it.strings("game_versions") }
        .mapNotNull(::parse)
        .maxByOrNull { it.published }

    fun parse(json: String): ModrinthVersion? = parse(Jackson.MAPPER.readTree(json))

    private fun parse(node: JsonNode): ModrinthVersion? {
        val files = node["files"]?.toList() ?: return null
        val file = files.firstOrNull { it["primary"]?.asBoolean() == true } ?: files.firstOrNull() ?: return null
        val sha512 = file["hashes"]?.text("sha512") ?: return null
        val asset = try {
            RuntimeAsset(file.field("filename"), file.field("url"), sha512.lowercase(), file["size"]?.asLong() ?: -1)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val dependencies = node["dependencies"]?.filter { it.text("dependency_type") == "required" }?.map { ModrinthVersion.Dependency(it.text("project_id"), it.text("version_id")) } ?: emptyList()
        return ModrinthVersion(
            id = node.text("id") ?: return null,
            project = node.text("project_id") ?: return null,
            number = node.text("version_number") ?: return null,
            published = node.text("date_published")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null,
            file = asset,
            dependencies = dependencies,
        )
    }
}

private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

private fun JsonNode.text(name: String): String? = get(name)?.takeIf { it.isTextual }?.asText()

private fun JsonNode.field(name: String): String = text(name) ?: throw RuntimeDownloadException(OwnText("singleplayer.error.metadata.missing", name))

private fun JsonNode.strings(name: String): List<String> = get(name)?.mapNotNull { it.takeIf(JsonNode::isTextual)?.asText() } ?: emptyList()
