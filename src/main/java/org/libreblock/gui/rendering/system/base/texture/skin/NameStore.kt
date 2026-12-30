/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.texture.skin

import org.libreblock.config.KeptFiles
import org.libreblock.config.ParseErrors
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.*

/** The name-to-id store `usercache.json` of spec other/gaps-6 statement 16.2, keyed by lowercased name. */
class NameStore(
    private val file: File?,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    class Entry(val id: UUID, val name: String, val expires: ZonedDateTime, var used: Long)

    private val entries = HashMap<String, Entry>()
    private var uses = 0L

    init {
        load()
    }

    /** The live entry of [key] (a lowercased name); an expired one is removed. */
    @Synchronized
    operator fun get(key: String): Entry? {
        val entry = entries[key] ?: return null
        if (entry.expires.isBefore(now())) {
            entries.remove(key)
            return null
        }
        entry.used = ++uses
        return entry
    }

    /** Stores [id] and [name] for [key] until a calendar month from now and writes the file. */
    @Synchronized
    fun put(key: String, id: UUID, name: String) {
        entries[key] = Entry(id, name, now().plusMonths(1), ++uses)
        if (entries.size > MAX) entries.remove(entries.minBy { it.value.used }.key)
        save()
    }

    /** The entries written to the file: the most recently used first, at most [MAX]. */
    @Synchronized
    fun saved(): List<Entry> = entries.values.sortedByDescending { it.used }.take(MAX)

    private fun load() {
        val file = file?.takeIf { it.isFile } ?: return
        val list = try {
            Jackson.MAPPER.readValue(file, List::class.java)
        } catch (error: IOException) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not read $file, looking the names up again: ${ParseErrors.describe(error)}" }
            null
        } ?: return
        var used = list.size.toLong()
        for (item in list) {
            if (entries.size >= MAX) break // the most recently used come first
            val map = item as? Map<*, *> ?: continue
            val id = runCatching { UUID.fromString(map["uuid"] as String) }.getOrNull() ?: continue
            val name = map["name"] as? String ?: continue
            val expires = runCatching { ZonedDateTime.parse(map["expiresOn"] as String, FORMAT) }.getOrNull() ?: continue
            entries[name.lowercase(Locale.ROOT)] = Entry(id, name, expires, used--)
        }
        uses = list.size.toLong()
        if (list.size > MAX) save()
    }

    private fun save() {
        val file = file ?: return
        val list = saved().map { mapOf("name" to it.name, "uuid" to it.id.toString(), "expiresOn" to FORMAT.format(it.expires)) }
        try {
            file.parentFile?.mkdirs()
            KeptFiles.replace(file.toPath(), Jackson.MAPPER.writeValueAsBytes(list))
        } catch (error: Exception) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not write $file: $error" }
        }
    }

    companion object {
        const val FILE = "usercache.json"
        const val MAX = 1000
        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT)
    }
}
