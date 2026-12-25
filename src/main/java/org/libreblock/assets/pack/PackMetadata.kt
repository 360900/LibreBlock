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

package org.libreblock.assets.pack

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationFeature
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

data class OverlayEntry(val directory: String, val range: FormatRange)

data class LanguageInfo(val region: String, val name: String, val bidirectional: Boolean = false)

class ResourceFilter(val entries: List<Pair<Regex?, Regex?>>) {

    fun coversNamespace(namespace: String) = entries.any { it.first?.containsMatchIn(namespace) ?: true }

    fun coversPath(path: String) = entries.any { it.second?.containsMatchIn(path) ?: true }
}

class PackMetadata(
    val description: Any,
    val range: FormatRange,
    val overlays: List<OverlayEntry> = emptyList(),
    val features: Set<String> = emptySet(),
    val filter: ResourceFilter? = null,
    val languages: Map<String, LanguageInfo> = emptyMap(),
    val type: PackType = PackType.RESOURCES,
) {
    val compatibility get() = range.compatibility(type.game)

    fun activeOverlays(game: PackFormat = type.game) = overlays.filter { game in it.range }.map { it.directory }

    fun described(description: Any) = PackMetadata(description, range, overlays, features, filter, languages, type)

    fun filtered(filter: ResourceFilter?) = PackMetadata(description, range, overlays, features, filter, languages, type)

    companion object {
        private val LOG: (String) -> Unit = { Log.log(LogMessageType.ASSETS, LogLevels.WARN) { it } }
        private val EXACT = Jackson.MAPPER.readerFor(Any::class.java).with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        private val OVERLAY_DIRECTORY = Regex("[a-zA-Z0-9_.-]+")
        private val FEATURES = setOf("minecraft:vanilla", "minecraft:trade_rebalance", "minecraft:redstone_experiments", "minecraft:minecart_improvements")

        fun parseRoot(data: ByteArray): Map<*, *> {
            val text = try {
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data))
                    .toString()
            } catch (_: Exception) {
                throw PackMetadataException("pack.mcmeta is not valid UTF-8")
            }
            val parser = Jackson.MAPPER.createParser(text)
            parser.disable(JsonParser.Feature.ALLOW_UNQUOTED_CONTROL_CHARS)
            if (parser.nextToken() == null) throw PackMetadataException("Empty pack.mcmeta")
            return EXACT.readValue<Any?>(parser) as? Map<*, *> ?: throw PackMetadataException("pack.mcmeta root is not an object")
        }

        private fun Any?.doubles(): Any? = when (this) {
            is BigDecimal -> toDouble()
            is Map<*, *> -> mapValues { it.value.doubles() }
            is List<*> -> map { it.doubles() }
            else -> this
        }

        private fun Any?.section(name: String): Map<*, *> = this as? Map<*, *> ?: throw PackMetadataException("$name is not an object")

        /** The `description` of section `pack`: a text component that must decode without error, else the pack is not listed (data/resource-packs). */
        fun readDescription(pack: Map<*, *>): Any {
            val description = pack["description"].doubles()
            if (description !is String && description !is Map<*, *> && description !is List<*>) throw PackMetadataException("Missing or invalid description")
            try {
                TextComponentDecoder.decode(description, registries = false)
            } catch (error: IllegalArgumentException) {
                throw PackMetadataException("Invalid description: ${error.message}")
            }
            return description
        }

        fun readPack(value: Any?, type: PackType = PackType.RESOURCES): Pair<Any, FormatRange> {
            val pack = value.section("pack")
            val description = readDescription(pack)
            val packFormat = pack["pack_format"]?.let { FormatRange.readInt(it) }
            val supported = pack["supported_formats"]?.let { FormatRange.readIntRange(it) }
            val min = pack["min_format"]?.let { PackFormat.read(it, false) }
            val max = pack["max_format"]?.let { PackFormat.read(it, true) }
            return Pair(description, FormatRange.validate(min, max, supported, packFormat, last = type.last))
        }

        fun readOverlays(value: Any?, type: PackType = PackType.RESOURCES, warn: (String) -> Unit = LOG): List<OverlayEntry> {
            val entries = (value.section("overlays")["entries"] as? List<*> ?: throw PackMetadataException("overlays.entries is not a list")).map { it.section("overlay entry") }
            class Raw(val directory: String, val min: PackFormat?, val max: PackFormat?, val formats: IntRange?)
            val raw = entries.map { entry ->
                val directory = entry["directory"] as? String ?: throw PackMetadataException("Overlay directory missing")
                if (!OVERLAY_DIRECTORY.matches(directory)) throw PackMetadataException("Invalid overlay directory: $directory")
                Raw(
                    directory,
                    entry["min_format"]?.let { PackFormat.read(it, false) },
                    entry["max_format"]?.let { PackFormat.read(it, true) },
                    entry["formats"]?.let { FormatRange.readIntRange(it) },
                )
            }
            val lowest = raw.minOfOrNull {
                when {
                    it.min != null && it.formats != null -> minOf(it.min.major, it.formats.first)
                    it.min != null -> it.min.major
                    it.formats != null -> it.formats.first
                    else -> PackFormat.OPEN
                }
            } ?: PackFormat.OPEN
            val multiVersion = lowest <= type.last
            val result = mutableListOf<OverlayEntry>()
            for (entry in raw) {
                if (entry.min == null && entry.max == null && entry.formats == null) {
                    warn("Overlay ${entry.directory} has no format range, skipping")
                    continue
                }
                if (multiVersion && entry.formats == null) throw PackMetadataException("Overlay ${entry.directory} needs formats")
                result += OverlayEntry(entry.directory, FormatRange.validate(entry.min, entry.max, entry.formats, null, overlay = true, multiVersion = multiVersion, last = type.last))
            }
            return result
        }

        fun readFeatures(value: Any?): Set<String> {
            val enabled = value.section("features")["enabled"] as? List<*> ?: throw PackMetadataException("features.enabled is not a list")
            return enabled.mapTo(LinkedHashSet()) {
                val id = it as? String ?: throw PackMetadataException("Invalid feature: $it")
                val full = if (':' in id) id else "minecraft:$id"
                if (full !in FEATURES) throw PackMetadataException("Unknown feature: $id")
                full
            }
        }

        fun readFilter(value: Any?): ResourceFilter {
            val block = value.section("filter")["block"] as? List<*> ?: throw PackMetadataException("filter.block is not a list")
            return ResourceFilter(block.map { entry ->
                val pattern = entry.section("filter entry")
                fun regex(key: String) = pattern[key]?.let { Regex(it as? String ?: throw PackMetadataException("Filter $key is not a string")) }
                Pair(regex("namespace"), regex("path"))
            })
        }

        fun readLanguages(value: Any?): Map<String, LanguageInfo> {
            val result = LinkedHashMap<String, LanguageInfo>()
            for ((code, info) in value.section("language")) {
                if (code !is String || code.length !in 1..16) throw PackMetadataException("Invalid language code: $code")
                val language = info.section("language $code")
                val region = (language["region"] as? String)?.takeIf { it.isNotEmpty() } ?: throw PackMetadataException("Invalid region for $code")
                val name = (language["name"] as? String)?.takeIf { it.isNotEmpty() } ?: throw PackMetadataException("Invalid name for $code")
                val bidirectional = language["bidirectional"]?.let { it as? Boolean ?: throw PackMetadataException("Invalid bidirectional for $code") } ?: false
                result[code] = LanguageInfo(region, name, bidirectional)
            }
            return result
        }

        private inline fun <T> optional(name: String, noinline warn: (String) -> Unit = LOG, block: () -> T): T? = try {
            block()
        } catch (error: Exception) {
            warn("Failed to parse pack.mcmeta section $name: $error")
            null
        }

        /** The vanilla pack's metadata: each section of [data] that is missing or fails to parse comes from [builtIn], as do all of them when [data] fails; the description is always LibreBlock's own */
        fun vanilla(data: ByteArray?, builtIn: PackMetadata): PackMetadata {
            val root = data?.let { optional("root") { parseRoot(it) } } ?: return builtIn
            val range = root["pack"]?.let { optional("pack") { readPack(it).second } } ?: builtIn.range
            val features = root["features"]?.let { optional("features") { readFeatures(it) } } ?: builtIn.features
            val overlays = root["overlays"]?.let { optional("overlays") { readOverlays(it) } } ?: builtIn.overlays
            val filter = root["filter"]?.let { optional("filter") { readFilter(it) } } ?: builtIn.filter
            val languages = root["language"]?.let { optional("language") { readLanguages(it) } } ?: builtIn.languages
            return PackMetadata(builtIn.description, range, overlays, features, filter, languages)
        }

        /** Returns null when the pack must not be listed */
        fun read(data: ByteArray?, name: String = "pack", type: PackType = PackType.RESOURCES, warn: (String) -> Unit = LOG): PackMetadata? {
            if (data == null) return null
            try {
                val root = parseRoot(data)
                val section = root["pack"] ?: return null
                val (description, range) = try {
                    readPack(section, type)
                } catch (error: PackMetadataException) {
                    warn("Invalid pack section of $name: ${error.message}")
                    Pair(readDescription(section.section("pack")), FormatRange.UNKNOWN)
                }
                val features = if (root.containsKey("features")) readFeatures(root["features"]) else emptySet()
                val overlays = if (root.containsKey("overlays")) readOverlays(root["overlays"], type, warn) else emptyList()
                val filter = root["filter"]?.let { optional("filter", warn) { readFilter(it) } }
                val languages = root["language"]?.let { optional("language", warn) { readLanguages(it) } } ?: emptyMap()
                return PackMetadata(description, range, overlays, features, filter, languages, type)
            } catch (error: Exception) {
                warn("Can not read pack.mcmeta of $name: $error")
                return null
            }
        }
    }
}
