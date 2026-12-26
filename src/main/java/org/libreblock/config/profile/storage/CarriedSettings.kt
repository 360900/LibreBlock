/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.storage

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode

/**
 * What the profile file of an older version holds for a place outside the profile. It stays in the file, in a field of its own, until it is written there:
 * a crash in between repeats the move, and a file without the field was moved before.
 */
object CarriedSettings {
    const val FIELD = "carry"

    /** Lines of the options file by key; there, even if empty, while the values of the profile are not in that file yet. */
    const val OPTIONS = "options"

    /** Entries of the server list. */
    const val SERVERS = "servers"

    /** The account profile the old launcher used. */
    const val ACCOUNTS = "accounts"

    private fun ObjectNode.child(name: String) = this[name] as? ObjectNode ?: putObject(name)

    /** Marks the older profile [data]: the options file takes its values. */
    fun mark(data: ObjectNode): ObjectNode = data.child(FIELD).child(OPTIONS)

    fun option(data: ObjectNode, key: String, line: String) {
        mark(data).put(key, line)
    }

    fun put(data: ObjectNode, name: String, value: JsonNode) {
        data.child(FIELD).replace(name, value)
    }

    fun of(storage: ProfileStorage?, name: String): JsonNode? = (storage as? FileStorage)?.carried?.get(name)

    /** [name] is in its new place for good: it leaves the file. */
    fun done(storage: FileStorage, name: String) {
        synchronized(storage) {
            val carried = storage.carried ?: return
            if (name !in carried.fieldNames().asSequence()) return
            storage.carried = carried.deepCopy().apply { remove(name) }.takeIf { !it.isEmpty }
        }
        storage.invalidate()
    }
}
