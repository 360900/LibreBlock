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
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode

/** Brings together what two clients made of the same profile file. */
internal object ProfileMerge {

    /** [own] with every field and entry that [other] changed since [base] and this client did not; both changing the same value leaves the own one. */
    fun merge(base: ObjectNode?, own: ObjectNode, other: ObjectNode): ObjectNode {
        val merged = own.deepCopy()
        for (name in own.fieldNames().asSequence().toSet() + other.fieldNames().asSequence()) {
            val before = base?.get(name)
            val mine = own[name]
            val theirs = other[name]
            if (mine == theirs || theirs == before) continue
            val value = if (mine == before) theirs else list(before, mine, theirs) ?: entries(before, mine, theirs)
            if (value == null) merged.remove(name) else merged.replace(name, value)
        }
        return merged
    }

    /** A list whose entries all have an id, like the worlds, by those: the own order, then what the other one added. Null for any other. */
    private fun list(before: JsonNode?, mine: JsonNode?, theirs: JsonNode?): JsonNode? {
        val own = byId(mine ?: return null) ?: return null
        val other = byId(theirs ?: return null) ?: return null
        return (mine as ArrayNode).arrayNode().addAll(merge(before?.let(::byId), own, other).toList())
    }

    private fun byId(node: JsonNode): ObjectNode? {
        val entries = node as? ArrayNode ?: return null
        val byId = entries.objectNode()
        for (entry in entries) byId.replace((entry as? ObjectNode)?.get("id")?.takeIf { it.isTextual }?.textValue() ?: return null, entry)
        return byId.takeIf { it.size() == entries.size() }
    }

    /** A map without entries can be left out. */
    private fun entries(before: JsonNode?, mine: JsonNode?, theirs: JsonNode?): JsonNode? {
        val some = (mine ?: theirs) as? ObjectNode ?: return mine
        if (mine != null && mine !is ObjectNode || theirs != null && theirs !is ObjectNode || before != null && before !is ObjectNode) return mine
        val empty = some.objectNode()
        val merged = merge(before as ObjectNode?, mine as ObjectNode? ?: empty, theirs as ObjectNode? ?: empty)
        return if (mine == null && merged.isEmpty) null else merged
    }
}
