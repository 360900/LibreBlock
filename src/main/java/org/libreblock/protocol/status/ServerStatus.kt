/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.status

import org.libreblock.data.language.ClientLanguage
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponentDecoder
import java.util.Base64
import java.util.UUID

/** A `minecraft:status_response` (spec ui/multiplayer-realms section 4.4); every field is leniently optional. */
class ServerStatus(
    data: Map<String, Any>,
) {
    var protocolId: Int? = null
        private set
    var serverBrand: String? = null
        private set

    var usedSlots: Int? = null
        private set
    var slots: Int? = null
        private set
    var sample: List<Pair<String, String>> = emptyList()
        private set

    var motd: ChatComponent = ChatComponent.EMPTY
        private set

    var favicon: ByteArray? = null
        private set
    var enforcesSecureChat = false
        private set
    var contact: String? = null
        private set

    init {
        runCatching {
            val version = data["version"] as? Map<*, *> ?: return@runCatching
            val name = version["name"] as String
            val protocol = (version["protocol"] as Number).toInt()
            serverBrand = name
            protocolId = protocol
        }
        runCatching {
            val players = data["players"] as? Map<*, *> ?: return@runCatching
            val max = (players["max"] as Number).toInt()
            val online = (players["online"] as Number).toInt()
            sample = runCatching { (players["sample"] as? List<*>)?.map { val entry = it as Map<*, *>; Pair(UUID.fromString(entry["id"] as String).toString(), entry["name"] as String) } }.getOrNull() ?: emptyList()
            slots = max
            usedSlots = online
        }
        data["description"]?.let { description ->
            motd = runCatching {
                TextComponentDecoder.strict { TextComponentDecoder.decode(description, registries = false) } // an invalid part empties it all, also one that sanitize would replace
                ChatComponent.ofTree(TextComponentDecoder.decode(sanitize(description), registries = false), ClientLanguage.view, null, restricted = true)
            }.getOrDefault(ChatComponent.EMPTY)
        }
        favicon = (data["favicon"] as? String)?.let(::decodeFavicon)
        enforcesSecureChat = data["enforcesSecureChat"] as? Boolean ?: false
        contact = data["contact"] as? String
    }

    override fun toString(): String {
        return "ServerStatus(protocolId=$protocolId, usedSlots=$usedSlots, slots=$slots)"
    }

    companion object {
        const val FAVICON_PREFIX = "data:image/png;base64,"
        const val MAX_DEPTH = 16
        const val MAX_COMPONENTS = 65536

        fun decodeFavicon(favicon: String): ByteArray? {
            if (!favicon.startsWith(FAVICON_PREFIX)) return null
            return runCatching { Base64.getDecoder().decode(favicon.substring(FAVICON_PREFIX.length).replace("\n", "")) }.getOrNull()
        }

        /** Replaces subtrees past depth 16 and components past the budget with `...` and player heads with their fallback. */
        fun sanitize(component: Any): Any {
            var budget = MAX_COMPONENTS
            fun visit(node: Any?, depth: Int): Any? {
                if (node == null) return null
                if (depth > MAX_DEPTH || budget <= 0) return "..."
                if (node is List<*>) return node.mapIndexed { index, entry -> visit(entry, if (index == 0) depth else depth + 1) } // the later entries are siblings of the first
                budget--
                return when (node) {
                    is Map<*, *> -> {
                        if (node["object"] == "player" || (node["object"] == null && "player" in node && "text" !in node && "translate" !in node)) return node["fallback"]?.let { visit(it, depth + 1) } ?: playerHead(node["player"])
                        val out = LinkedHashMap<Any?, Any?>(node)
                        for (key in arrayOf("extra", "with")) (node[key] as? List<*>)?.let { list -> out[key] = list.map { visit(it, depth + 1) } }
                        if ("translate" !in node) node["fallback"]?.let { out["fallback"] = visit(it, depth + 1) } // that of a translation is a string
                        (node["hover_event"] as? Map<*, *>)?.let { hover -> if (hover["action"] == "show_text" && "value" in hover) out["hover_event"] = hover + ("value" to visit(hover["value"], depth + 1)) }
                        out
                    }

                    else -> node
                }
            }
            return visit(component, 0)!!
        }

        private fun playerHead(player: Any?): String {
            val name = when (player) {
                is String -> player
                is Map<*, *> -> player["name"] as? String
                else -> null
            } ?: return "[unknown player head]"
            return "[$name head]"
        }
    }
}
