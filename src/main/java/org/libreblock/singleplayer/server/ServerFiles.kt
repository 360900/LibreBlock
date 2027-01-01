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

import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.config.KeptFiles
import org.libreblock.config.SettingsNotices
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.language.OwnFileError
import org.libreblock.data.language.OwnText
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets.ISO_8859_1
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

object ServerFiles {
    const val EULA = "eula.txt"
    const val PROPERTIES = "server.properties"
    const val OPERATORS = "ops.json"
    private const val TEMPORARY_OPERATOR = ".difficulty-lock-operator"
    private val BANS = listOf("banned-players.json", "banned-ips.json")
    const val MODS = "mods"
    const val MANAGED_MODS = ".libreblock-managed"
    const val LEFTOVERS = "pumpkin.toml"

    fun eula(directory: Path) = write(directory.resolve(EULA), "eula=true\n")

    fun properties(directory: Path, values: Map<String, String>) {
        val file = directory.resolve(PROPERTIES)
        val remaining = LinkedHashMap(values)
        val lines = readable(finished(file))
        val merged = lines.mapNotNull { line ->
            val key = key(line) ?: return@mapNotNull line
            val value = remaining.remove(key)
            when {
                value != null -> "$key=${escape(value)}"
                key !in values -> line
                else -> null
            }
        } + remaining.map { (key, value) -> "$key=${escape(value)}" }
        write(file, merged.joinToString("\n", postfix = "\n").toByteArray(UTF_8), private(file))
    }

    /** Reads `server.properties` as the server does: UTF-8, ISO-8859-1 when not valid UTF-8 (statement 1). */
    fun read(directory: Path): Map<String, String> {
        val file = directory.resolve(PROPERTIES)
        if (!Files.isRegularFile(file)) return emptyMap()
        val text = readText(file)
        val properties = java.util.Properties()
        properties.load(entries(text.reader().readLines()).filter(::valid).joinToString("\n").reader())
        return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
    }

    /** The entries of [file] without damaged ones, which would stop the start of the server; a copy keeps those. */
    private fun readable(file: Path): List<String> {
        if (!Files.isRegularFile(file)) return emptyList()
        val entries = entries(readText(file).reader().readLines())
        val valid = entries.filter(::valid)
        if (valid.size == entries.size) return entries
        val kept = KeptFiles.copy(file, ".corrupt", private(file))
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read all of $file. It was kept as $kept" }
        SettingsNotices += SettingsNotices.Notice(SettingsNotices.DROPPED, "${file.parent.fileName}/${kept.fileName}")
        return valid
    }

    /** Whether [entry] has no broken `\u` escape and no zeros, as a power loss leaves them. */
    private fun valid(entry: String) = '\u0000' !in entry && try {
        key(entry)
        true
    } catch (_: IllegalArgumentException) {
        false
    }

    /** Where to read the `server.properties` [file] from, whose last save may have been cut off. */
    internal fun finished(file: Path) = KeptFiles.readable(file, private(file))

    private fun readText(file: Path): String {
        val bytes = Files.readAllBytes(file)
        return try {
            UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, ISO_8859_1)
        }
    }

    /** Writes `ops.json` with the local player at level 4 when commands are allowed, keeping the other entries the server would read; [uuid] is the id the server gives the player at login. */
    fun operators(directory: Path, player: String, operator: Boolean, uuid: UUID = ResolvableProfile.offline(player)) {
        if (!keep(directory.resolve(OPERATORS), OperatorFile::complete)) return
        val entries = operators(directory).filter { it.uuid != uuid }.toMutableList()
        if (operator) entries += OperatorEntry(uuid, player, 4, false)
        write(directory.resolve(OPERATORS), OperatorFile.write(entries))
    }

    /** Remember whom to remove before making the temporary grant. */
    fun markTemporaryOperator(directory: Path, id: UUID): Path = directory.resolve(TEMPORARY_OPERATOR).also {
        check(Files.notExists(it)) { "A temporary operator has not been removed" }
        KeptFiles.replace(it, id.toString().toByteArray(UTF_8), sync = true)
    }

    fun operatorAbsent(directory: Path, id: UUID): Boolean {
        val file = directory.resolve(OPERATORS)
        if (Files.notExists(file)) return true
        val text = Files.readString(file)
        return OperatorFile.complete(text) && OperatorFile.read(text).none { it.uuid == id }
    }

    /** Only after the server is gone, before letting another server use the world. */
    fun clearTemporaryOperator(directory: Path, host: UUID) {
        val mark = directory.resolve(TEMPORARY_OPERATOR)
        if (Files.notExists(mark)) return
        val id = try {
            val saved = Files.readString(mark)
            UUID.fromString(saved).takeIf { it.toString().equals(saved, ignoreCase = true) } ?: host
        } catch (_: IOException) {
            host
        } catch (_: IllegalArgumentException) {
            host
        }
        val file = directory.resolve(OPERATORS)
        if (!operatorAbsent(directory, id)) {
            if (!keep(file, OperatorFile::complete)) throw IOException("Could not keep the damaged $file")
            KeptFiles.replace(file, OperatorFile.write(operators(directory).filterNot { it.uuid == id }).toByteArray(UTF_8), sync = true)
        }
        Files.delete(mark)
    }

    /** The server hangs at a damaged ban list, as a kill while it writes one leaves it: the bans before the damage stay. Fails if a list can not be read, or a damaged one not be kept. */
    fun bans(directory: Path) {
        for (file in BANS.map(directory::resolve)) {
            if (Files.notExists(file)) continue
            val text = try {
                String(Files.readAllBytes(file), UTF_8)
            } catch (error: IOException) {
                throw OwnFileError(OwnText("singleplayer.error.file.unreadable", file.toString()), error)
            }
            val bans = repairedBans(text) ?: continue
            if (!keep(file) { repairedBans(it) == null }) throw OwnFileError(OwnText("singleplayer.error.file.damaged", file.toString()))
            write(file, bans)
        }
    }

    /** The objects of the array in [text] up to where it is damaged; null if nothing is. */
    private fun repairedBans(text: String): String? {
        if (text.isBlank()) return null
        val bans = Jackson.MAPPER.createArrayNode()
        try {
            Jackson.MAPPER.factory.createParser(text).use {
                if (it.nextToken() == JsonToken.START_ARRAY) while (it.nextToken() == JsonToken.START_OBJECT) bans.add(it.readValueAsTree<JsonNode>())
                if (it.currentToken() == JsonToken.END_ARRAY && it.nextToken() == null) return null
            }
        } catch (_: IOException) {
        }
        return Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(bans) + "\n"
    }

    /** Copies a player list that can not be read completely; false where that fails, and the list must stay as it is. */
    private fun keep(file: Path, complete: (String) -> Boolean): Boolean {
        if (Files.notExists(file) || ignoreAll { complete(Files.readString(file)) } == true) return true
        val kept = ignoreAll { KeptFiles.copy(file, ".corrupt") }
        val notice = if (kept == null) SettingsNotices.UNREADABLE else SettingsNotices.DROPPED
        SettingsNotices += SettingsNotices.Notice(notice, "${file.parent.fileName}/${(kept ?: file).fileName}")
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read all of $file. ${if (kept == null) "It is left as it is" else "It was kept as $kept"}" }
        return kept != null
    }

    /** The saved operators; none while `ops.json` is missing or unreadable. */
    fun operators(directory: Path): List<OperatorEntry> = try {
        OperatorFile.read(Files.readString(directory.resolve(OPERATORS)))
    } catch (_: IOException) {
        emptyList()
    }

    fun cleanup(directory: Path) {
        Files.deleteIfExists(directory.resolve(LEFTOVERS))
    }

    /** Hard-links every file below [source] into the same place below [target]. */
    fun linkTree(source: Path, target: Path) {
        if (!Files.isDirectory(source)) return
        Files.walk(source).use { files ->
            for (file in files) {
                if (!Files.isRegularFile(file)) continue
                link(file, target.resolve(source.relativize(file).toString()))
            }
        }
    }

    fun mods(directory: Path, mods: List<Path>) {
        val folder = directory.resolve(MODS)
        Files.createDirectories(folder)
        val managed = folder.resolve(MANAGED_MODS)
        val names = mods.map { it.fileName.toString() }.toSet()
        if (Files.isRegularFile(managed)) {
            var unread = false
            for (name in String(Files.readAllBytes(managed), UTF_8).lines()) {
                if (name.isBlank() || name in names || '/' in name || '\\' in name) continue
                val mod = try {
                    folder.resolve(name)
                } catch (_: InvalidPathException) {
                    unread = true
                    continue
                }
                if (Files.isRegularFile(mod, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(mod)) Files.delete(mod)
            }
            if (unread) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read all of $managed, mods of an earlier start may stay in $folder" }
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

    /** Gives [target] the modification time of [source]: the JVM maps a class archive only for class path jars of the size and time it was made with. */
    fun time(source: Path, target: Path) {
        val time = Files.getLastModifiedTime(source)
        if (Files.getLastModifiedTime(target) != time) Files.setLastModifiedTime(target, time)
    }

    /** Joins each line ending in an odd number of backslashes, outside comments, with the next one, as the server reads them. */
    private fun entries(lines: List<String>): List<String> {
        val entries = ArrayList<String>()
        var continued = false
        for (line in lines) {
            if (continued) entries[entries.lastIndex] += "\n$line" else entries += line
            val entry = entries.last().trimStart()
            continued = !entry.startsWith('#') && !entry.startsWith('!') && entry.takeLastWhile { it == '\\' }.length % 2 == 1
        }
        return entries
    }

    private fun key(entry: String): String? = java.util.Properties().apply { load(StringReader(entry)) }.stringPropertyNames().singleOrNull()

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

    private fun write(file: Path, content: String) = write(file, content.toByteArray(UTF_8))

    /** The management secret is for the owner only, unless the world is shared with other users, who start it, too. */
    private fun private(file: Path) = file.fileName.toString() == PROPERTIES && !KeptFiles.shared(file.parent)

    internal fun write(file: Path, content: ByteArray, private: Boolean = private(file)) {
        Files.createDirectories(file.parent)
        val part = KeptFiles.temporary(file)
        try {
            KeptFiles.write(part, content, file, private = private)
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
