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

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import org.libreblock.util.json.Jackson
import java.util.UUID

data class OperatorEntry(
    val uuid: UUID,
    val name: String,
    val level: Int = 0,
    val bypassesPlayerLimit: Boolean = false,
)

/** `ops.json` as the 26.4 server reads and writes it (spec protocol/server-management 70 item 2). */
object OperatorFile {

    /** The entries the server keeps; reading stops at the first decoding failure and keeps what came before. */
    fun read(text: String?): List<OperatorEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val root = try {
            Jackson.MAPPER.readTree(text)
        } catch (_: Exception) {
            return emptyList()
        }
        if (root == null || !root.isArray) return emptyList()
        val entries = LinkedHashMap<UUID, OperatorEntry>()
        for (element in root) {
            if (!element.isObject) break
            val uuid = element["uuid"]
            val name = element["name"]
            if (uuid.unreadable() || name.unreadable()) break
            val level = element["level"]
            if (level != null && !(level.isIntegralNumber && level.canConvertToInt())) break
            val bypass = element["bypassesPlayerLimit"]
            if (bypass != null && !bypass.isBoolean) break
            if (uuid == null || name == null) continue
            val id = try {
                UUID.fromString(uuid.asText())
            } catch (_: IllegalArgumentException) {
                continue
            }
            entries.remove(id)
            entries[id] = OperatorEntry(id, name.asText(), level?.intValue()?.coerceIn(0, 4) ?: 0, bypass?.booleanValue() ?: false)
        }
        return entries.values.toList()
    }

    /** Whether [read] keeps every entry of [text]. */
    fun complete(text: String): Boolean {
        if (text.isBlank()) return true
        val root = try {
            Jackson.MAPPER.readTree(text)
        } catch (_: Exception) {
            return false
        }
        return root.isArray && read(text).size == root.size()
    }

    fun write(entries: List<OperatorEntry>): String {
        if (entries.isEmpty()) return "[]\n"
        val array = JsonNodeFactory.instance.arrayNode()
        for (entry in entries) {
            array.addObject().put("uuid", entry.uuid.toString()).put("name", entry.name).put("level", entry.level.coerceIn(0, 4)).put("bypassesPlayerLimit", entry.bypassesPlayerLimit)
        }
        return Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(array) + "\n"
    }

    private fun JsonNode?.unreadable() = this != null && (isNull || isContainerNode)
}
