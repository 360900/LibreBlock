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

package org.libreblock.singleplayer.server

import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.util.json.Jackson
import java.io.IOException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

object ServerFiles {
    const val EULA = "eula.txt"
    const val PROPERTIES = "server.properties"
    const val OPERATORS = "ops.json"
    const val MODS = "mods"
    const val MANAGED_MODS = ".libreblock-managed"

    fun eula(directory: Path) = write(directory.resolve(EULA), "eula=true\n")

    fun properties(directory: Path, values: Map<String, String>) {
        val file = directory.resolve(PROPERTIES)
        val remaining = LinkedHashMap(values)
        val lines = if (Files.isRegularFile(file)) Files.readAllLines(file, UTF_8) else emptyList()
        val merged = lines.map { line ->
            val key = key(line) ?: return@map line
            remaining.remove(key)?.let { "$key=${escape(it)}" } ?: line
        } + remaining.map { (key, value) -> "$key=${escape(value)}" }
        write(file, merged.joinToString("\n", postfix = "\n"))
    }

    fun read(directory: Path): Map<String, String> {
        val file = directory.resolve(PROPERTIES)
        if (!Files.isRegularFile(file)) return emptyMap()
        val properties = java.util.Properties()
        Files.newBufferedReader(file, UTF_8).use { properties.load(it) }
        return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
    }

    fun operators(directory: Path, player: String, operator: Boolean) {
        val file = directory.resolve(OPERATORS)
        val uuid = ResolvableProfile.offline(player).toString()
        val existing = try {
            Jackson.MAPPER.readTree(file.toFile()) as? ArrayNode
        } catch (_: IOException) {
            null
        }
        val entries = JsonNodeFactory.instance.arrayNode()
        existing?.filter { it["uuid"]?.asText() != uuid }?.forEach { entries.add(it) }
        if (operator) {
            entries.addObject().put("uuid", uuid).put("name", player).put("level", 4).put("bypassesPlayerLimit", false)
        }
        write(file, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(entries) + "\n")
    }

    fun mods(directory: Path, mods: List<Path>) {
        val folder = directory.resolve(MODS)
        Files.createDirectories(folder)
        val managed = folder.resolve(MANAGED_MODS)
        val names = mods.map { it.fileName.toString() }.toSet()
        if (Files.isRegularFile(managed)) {
            for (name in Files.readAllLines(managed, UTF_8)) {
                if (name.isBlank() || name in names || '/' in name || '\\' in name) continue
                Files.deleteIfExists(folder.resolve(name))
            }
        }
        for (mod in mods) link(mod, folder.resolve(mod.fileName.toString()))
        write(managed, names.sorted().joinToString("\n", postfix = "\n"))
    }

    fun link(source: Path, target: Path) {
        if (Files.isRegularFile(target)) {
            if (Files.isSameFile(source, target)) return
            if (Files.size(source) == Files.size(target) && Files.mismatch(source, target) == -1L) return
        }
        Files.createDirectories(target.parent)
        val part = target.resolveSibling("${target.fileName}.part")
        Files.deleteIfExists(part)
        try {
            try {
                Files.createLink(part, source)
            } catch (_: IOException) {
                Files.copy(source, part)
            } catch (_: UnsupportedOperationException) {
                Files.copy(source, part)
            }
            move(part, target)
        } finally {
            Files.deleteIfExists(part)
        }
    }

    private fun key(line: String): String? {
        val trimmed = line.trimStart()
        if (trimmed.isEmpty() || trimmed[0] == '#' || trimmed[0] == '!') return null
        val end = trimmed.indexOfFirst { it == '=' || it == ':' || it.isWhitespace() }
        return if (end <= 0) null else trimmed.substring(0, end)
    }

    fun escape(value: String): String = buildString {
        for ((index, char) in value.withIndex()) {
            when {
                char == '\\' -> append("\\\\")
                char == ' ' && index == 0 -> append("\\ ")
                char == '\t' -> append("\\t")
                char == '\n' -> append("\\n")
                char == '\r' -> append("\\r")
                char == '\u000c' -> append("\\f")
                char == '=' || char == ':' || char == '#' || char == '!' -> append('\\').append(char)
                char < ' ' || char > '~' -> append("\\u%04X".format(char.code))
                else -> append(char)
            }
        }
    }

    private fun write(file: Path, content: String) {
        Files.createDirectories(file.parent)
        val part = file.resolveSibling("${file.fileName}.tmp")
        try {
            Files.writeString(part, content, UTF_8)
            move(part, file)
        } finally {
            Files.deleteIfExists(part)
        }
    }

    private fun move(source: Path, target: Path) {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
