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
package org.libreblock.data.text

import org.libreblock.data.builtin.EntityTypeTable
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.datafixer.stack.ComponentFixer
import org.libreblock.datafixer.stack.EntityDataFixer
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.URI
import java.util.*

/**
 * Strict decode of a received text component (NBT or JSON).
 * Returns the tree with the matched content form under `type` and lenient fields resolved, or throws on any invalid value.
 */
object TextComponentDecoder {
    const val MAX_DEPTH = 512
    val CONTENTS = arrayOf("text", "translatable", "keybind", "score", "selector", "nbt", "object")

    fun contentType(map: Map<*, *>): String? = (map["type"] as? String)?.takeIf { it in CONTENTS } ?: when {
        "text" in map || "" in map -> "text"
        "translate" in map -> "translatable"
        "keybind" in map -> "keybind"
        "score" in map -> "score"
        "selector" in map -> "selector"
        "nbt" in map -> "nbt"
        "object" in map || "sprite" in map || "player" in map -> "object"
        else -> null
    }

    private val SOURCES = arrayOf("entity", "block", "storage")
    private val OBJECTS = arrayOf("atlas", "player")
    private val FLAGS = arrayOf("bold", "italic", "underlined", "strikethrough", "obfuscated")

    fun decode(value: Any?, registries: Boolean = true): Any = decode(value, registries, null)

    /** With [renamed], item and entity type ids of older releases in hover events are read as today's: a proxy that translates for an older server leaves them as they are. */
    fun decode(value: Any?, registryAccess: Boolean, registries: Registries?, lookup: DialogCodec.DialogLookup? = null, renamed: Boolean = false): Any = Decoder(registryAccess, registries, lookup, renamed = renamed).component(value, 0)

    /**
     * Decodes and checks registry references in the same pass. With [reference], every registry-bound id is reported to it instead of being looked up;
     * otherwise item and entity type ids in hover events are checked against [registries]. [dialog], when given, decodes each `show_dialog` value (id or inline).
     */
    fun decodeChecked(value: Any?, registryAccess: Boolean, registries: Registries?, lookup: DialogCodec.DialogLookup? = null, reference: ((String, String) -> Unit)? = null, dialog: ((Any) -> Unit)? = null): Any {
        return Decoder(registryAccess, registries, lookup, reference, true, dialog).component(value, 0)
    }

    private val strict = ThreadLocal.withInitial { false }

    /**
     * Runs [action] with every text it decodes failing on a hover event with an unregistered item, entity type or persistent component type. Texts
     * of packets, commands and items typed in are such; in data that is only stored or synchronized just the hover event is left out.
     */
    fun <T> strict(action: () -> T): T {
        val previous = strict.get()
        strict.set(true)
        try {
            return action()
        } finally {
            strict.set(previous)
        }
    }

    private class UnknownReference(message: String) : IllegalArgumentException(message)

    fun color(value: Any?): String {
        val text = value as? String ?: fail("Color is not a string")
        if (ChatColors.NAME_MAP[text] != null) return text
        if (!text.startsWith("#")) fail("Invalid color $text")
        val number = text.substring(1).toIntOrNull(16) ?: fail("Invalid color $text")
        if (number !in 0..0xFFFFFF) fail("Color out of range $text")
        return "#%06X".format(number)
    }

    fun shadowColor(value: Any?): Int = when (value) {
        is Number -> if (value is Float || value is Double) value.toInt() else value.toLong().toInt()
        is List<*> -> {
            if (value.size != 4 || value.any { it !is Number }) fail("Shadow color needs four floats")
            val channels = value.map { channel((it as Number).toFloat()) }
            (channels[3] shl 24) or (channels[0] shl 16) or (channels[1] shl 8) or channels[2]
        }

        else -> fail("Invalid shadow color $value")
    }

    private fun channel(value: Float): Int {
        val product = value * 255.0f
        val int = when {
            product.isNaN() -> 0
            product >= Int.MAX_VALUE.toFloat() -> Int.MAX_VALUE
            product <= Int.MIN_VALUE.toFloat() -> Int.MIN_VALUE
            else -> kotlin.math.floor(product).toInt()
        }
        return int and 0xFF
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)

    private fun unwrap(value: Any?): Any? = if (value is Map<*, *> && value.size == 1 && value.containsKey("")) value[""] else value

    private fun list(value: Any?): List<Any?> = when (value) {
        is List<*> -> value
        is IntArray -> value.toList()
        is ByteArray -> value.toList()
        is LongArray -> value.toList()
        else -> fail("Expected a list: $value")
    }

    private class Decoder(
        val registryAccess: Boolean,
        val registries: Registries?,
        val lookup: DialogCodec.DialogLookup?,
        val reference: ((String, String) -> Unit)? = null,
        val checkReferences: Boolean = false,
        val dialog: ((Any) -> Unit)? = null,
        val renamed: Boolean = false,
    ) {

        fun component(value: Any?, depth: Int): Any {
            if (depth > MAX_DEPTH) fail("Text component nested too deeply")
            return when (val node = value) {
                is String -> node
                is List<*> -> list(node, depth)
                is Map<*, *> -> map(node, depth)
                else -> fail("Invalid text component: $node")
            }
        }

        private fun list(node: List<*>, depth: Int): Any {
            if (node.isEmpty()) fail("Empty text component list")
            val first = component(unwrap(node[0]), depth + 1)
            if (node.size == 1) return first
            val siblings = node.subList(1, node.size).map { component(unwrap(it), depth + 1) }
            if (first is String) return linkedMapOf("type" to "text", "text" to first, "extra" to siblings)
            val map = LinkedHashMap(first as Map<*, *>)
            map["extra"] = ((map["extra"] as List<*>?) ?: emptyList<Any>()) + siblings
            return map
        }

        private fun map(node: Map<*, *>, depth: Int): Any {
            val out = linkedMapOf<Any?, Any?>()
            val type = node["type"]
            if (type != null) {
                if (type !is String || type !in CONTENTS) fail("Unknown text component type $type")
                out.putAll(content(type, node, depth))
            } else {
                var error: Exception? = null
                for (candidate in CONTENTS) {
                    if (!present(candidate, node)) continue
                    try {
                        out.putAll(content(candidate, node, depth)); break
                    } catch (exception: Exception) {
                        if (explicit(candidate, node)) throw exception
                        error = exception
                    }
                }
                if (out.isEmpty()) throw IllegalArgumentException("No text component content matches", error)
            }
            node["extra"]?.let { extra ->
                val list = list(extra)
                if (list.isEmpty()) fail("Empty extra")
                out["extra"] = list.map { component(unwrap(it), depth + 1) }
            }
            style(node, out, depth)
            if (out.size == 2 && out["type"] == "text") return out["text"]!!
            return out
        }

        private fun present(type: String, node: Map<*, *>) = when (type) {
            "translatable" -> "translate" in node
            "object" -> "object" in node || "sprite" in node || "player" in node
            else -> type in node
        }

        /** Whether [node] names its source or object kind itself, so a failure of [type] is final. */
        private fun explicit(type: String, node: Map<*, *>) = type == "nbt" && node["source"] != null || type == "object" && node["object"] != null

        private fun string(node: Map<*, *>, key: String) = node[key] as? String ?: fail("Missing string $key")

        private fun bool(value: Any?): Boolean = when (value) {
            is Boolean -> value
            is Number -> value.toDouble() != 0.0
            else -> fail("Expected a boolean: $value")
        }

        private fun lenientBool(value: Any?) = if (value == null) false else try {
            bool(value)
        } catch (error: IllegalArgumentException) {
            false
        }

        private fun identifier(value: Any?): String {
            val text = value as? String ?: fail("Expected an identifier: $value")
            if (!TextSyntax.isIdentifier(text)) fail("Invalid identifier $text")
            return if (':' in text) (if (text.startsWith(':')) "minecraft$text" else text) else "minecraft:$text"
        }

        private fun content(type: String, node: Map<*, *>, depth: Int): Map<String, Any?> {
            val out = linkedMapOf<String, Any?>("type" to type)
            when (type) {
                "text" -> out["text"] = string(node, "text")
                "translatable" -> {
                    out["translate"] = string(node, "translate")
                    (node["fallback"] as? String)?.let { out["fallback"] = it }
                    node["with"]?.let { out["with"] = list(it).map { argument(it, depth) } }
                }

                "keybind" -> out["keybind"] = string(node, "keybind")
                "score" -> {
                    val score = node["score"] as? Map<*, *> ?: fail("Invalid score")
                    out["score"] = mapOf("name" to string(score, "name"), "objective" to string(score, "objective"))
                }

                "selector" -> {
                    val selector = string(node, "selector")
                    if (!TextSyntax.isSelector(selector)) fail("Invalid selector $selector")
                    out["selector"] = selector
                    node["separator"]?.let { out["separator"] = component(it, depth + 1) }
                }

                "nbt" -> nbt(node, out, depth)
                "object" -> objectContent(node, out, depth)
            }
            return out
        }

        private fun argument(value: Any?, depth: Int): Any = when (val node = unwrap(value)) {
            is String, is Number, is Boolean -> node
            else -> component(node, depth + 1)
        }

        private fun nbt(node: Map<*, *>, out: MutableMap<String, Any?>, depth: Int) {
            val path = string(node, "nbt")
            if (!TextSyntax.isNbtPath(path)) fail("Invalid nbt path $path")
            out["nbt"] = path
            val interpret = lenientBool(node["interpret"])
            val plain = lenientBool(node["plain"])
            if (interpret && plain) fail("interpret and plain are exclusive")
            out["interpret"] = interpret
            out["plain"] = plain
            node["separator"]?.let { separator -> runCatching { component(separator, depth + 1) }.getOrNull()?.let { out["separator"] = it } }
            val source = node["source"]
            if (source != null) {
                if (source !is String || source !in SOURCES) fail("Unknown nbt source $source")
                out[source] = source(source, node)
                return
            }
            for (candidate in SOURCES) {
                if (candidate !in node) continue
                out[candidate] = runCatching { source(candidate, node) }.getOrNull() ?: continue
                return
            }
            fail("Missing nbt source")
        }

        private fun source(source: String, node: Map<*, *>): String {
            val value = string(node, source)
            val valid = when (source) {
                "entity" -> TextSyntax.isSelector(value)
                "block" -> TextSyntax.isBlockPosition(value)
                else -> return identifier(value)
            }
            if (!valid) fail("Invalid nbt $source $value")
            return value
        }

        private fun objectContent(node: Map<*, *>, out: MutableMap<String, Any?>, depth: Int) {
            val kind = node["object"]
            if (kind != null) {
                if (kind !is String || kind !in OBJECTS) fail("Unknown object type $kind")
                objectInfo(kind, node, out)
                node["fallback"]?.let { out["fallback"] = component(it, depth + 1) }
                return
            }
            val candidateOut = linkedMapOf<String, Any?>()
            val matched = OBJECTS.firstOrNull { candidate -> (if (candidate == "atlas") "sprite" else "player") in node && runCatching { objectInfo(candidate, node, candidateOut) }.isSuccess }
            if (matched == null) fail("No object content matches")
            out.putAll(candidateOut)
            node["fallback"]?.let { out["fallback"] = component(it, depth + 1) }
        }

        private fun objectInfo(kind: String, node: Map<*, *>, out: MutableMap<String, Any?>) {
            if (kind == "atlas") {
                val sprite = identifier(node["sprite"])
                out["object"] = "atlas"
                out["atlas"] = node["atlas"]?.let { identifier(it) } ?: "minecraft:blocks"
                out["sprite"] = sprite
                return
            }
            val profile = profile(node["player"])
            out["object"] = "player"
            out["player"] = profile
            out["hat"] = node["hat"]?.let { bool(it) } ?: true
        }

        private fun profile(value: Any?): Map<String, Any?> {
            if (value is String) return mapOf("name" to name(value))
            val map = value as? Map<*, *> ?: fail("Invalid profile $value")
            val out = linkedMapOf<String, Any?>()
            map["name"]?.let { out["name"] = name(it) }
            map["id"]?.let { out["id"] = uuid(it, false) }
            map["properties"]?.let { properties ->
                val parsed = properties(properties)
                if (parsed.isNotEmpty()) out["properties"] = parsed
            }
            for (key in arrayOf("texture", "cape", "elytra")) map[key]?.let { out[key] = identifier(it) }
            map["model"]?.let { if (it != "slim" && it != "wide") fail("Invalid model $it"); out["model"] = it }
            return out
        }

        /** Validates either properties form and returns the regrouped property list (map form expanded in bucket order). */
        private fun properties(value: Any?): List<Map<String, Any?>> {
            if (value is Map<*, *>) {
                if (value.size > 16) fail("Too many profile properties")
                for ((key, values) in value) if (key !is String || values !is List<*> || values.any { it !is String }) fail("Invalid profile properties")
                return ResolvableProfile.properties(value)
            }
            val list = list(value)
            if (list.size > 16) fail("Too many profile properties")
            for (property in list) {
                val entry = property as? Map<*, *> ?: fail("Invalid profile property"); val name = string(entry, "name"); val text = string(entry, "value")
                if (name.length > 64 || text.length > 32767) fail("Profile property too long")
                entry["signature"]?.let { if (it !is String || it.length > 1024) fail("Invalid profile signature") }
            }
            return ResolvableProfile.properties(list)
        }

        private fun name(value: Any?): String {
            val name = value as? String ?: fail("Invalid profile name $value")
            if (name.length > 16 || name.any { it.code !in 33..126 }) fail("Invalid profile name $name")
            return name
        }

        private fun uuid(value: Any?, string: Boolean): UUID {
            if (value is UUID) return value
            if (string && value is String) return UUID.fromString(value)
            val ints = list(value)
            if (ints.size != 4 || ints.any { it !is Int }) fail("Invalid uuid $value")
            val parts = ints.map { (it as Int).toLong() and 0xFFFFFFFFL }
            return UUID((parts[0] shl 32) or parts[1], (parts[2] shl 32) or parts[3])
        }

        private fun style(node: Map<*, *>, out: MutableMap<Any?, Any?>, depth: Int) {
            node["color"]?.let { out["color"] = color(it) }
            node["shadow_color"]?.let { out["shadow_color"] = shadowColor(it) }
            for (flag in FLAGS) node[flag]?.let { out[flag] = bool(it) }
            node["font"]?.let { out["font"] = identifier(it) }
            node["insertion"]?.let { out["insertion"] = it as? String ?: fail("Invalid insertion") }
            node["click_event"]?.let { out["click_event"] = click(it as? Map<*, *> ?: fail("Invalid click event")) }
            node["hover_event"]?.let { event ->
                try {
                    out["hover_event"] = hover(event as? Map<*, *> ?: fail("Invalid hover event"), depth)
                } catch (error: UnknownReference) {
                    if (strict.get()) throw error
                    Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Leaving out a hover event: ${error.message}" }
                }
            }
        }

        private fun click(event: Map<*, *>): Map<String, Any?> {
            val action = string(event, "action")
            val out = linkedMapOf<String, Any?>("action" to action)
            when (action) {
                "open_url" -> {
                    val url = string(event, "url")
                    val scheme = URI(url).scheme ?: fail("Url without scheme")
                    if (scheme.lowercase() != "http" && scheme.lowercase() != "https") fail("Unsupported url scheme $scheme")
                    out["url"] = url
                }

                "run_command", "suggest_command" -> {
                    val command = string(event, "command")
                    if (command.any { it.code == 167 || it.code < 32 || it.code == 127 }) fail("Illegal command")
                    out["command"] = command
                }

                "show_dialog" -> {
                    val dialog = event["dialog"] ?: fail("Missing dialog")
                    if (dialog !is Map<*, *> && !registryAccess) fail("Dialogs need registry access")
                    val id = if (dialog is Map<*, *>) null else identifier(dialog)
                    when {
                        this.dialog != null -> this.dialog.invoke(dialog)
                        dialog is Map<*, *> && reference != null -> DialogCodec.decode(dialog, registries, null, lookup ?: DialogCodec.ANY, reference)
                        dialog is Map<*, *> -> DialogCodec.decode(dialog, registries, lookup = if (registryAccess) lookup ?: DialogCodec.ANY else null, registryAccess = registryAccess)
                        else -> reference?.invoke("dialog", id!!)
                    }
                    out["dialog"] = id ?: dialog
                }

                "change_page" -> {
                    val page = (event["page"] as? Number)?.toInt() ?: fail("Missing page")
                    if (page < 1) fail("Page must be at least 1")
                    out["page"] = page
                }

                "copy_to_clipboard" -> out["value"] = string(event, "value")
                "custom" -> {
                    out["id"] = identifier(event["id"])
                    event["payload"]?.let { out["payload"] = it }
                }

                else -> fail("Unknown click action $action")
            }
            return out
        }

        private inline fun known(kind: String, id: String, registered: (ResourceLocation) -> Boolean) {
            if (!registered(ResourceLocation.of(id))) throw UnknownReference("Unknown $kind $id")
        }

        private fun hover(event: Map<*, *>, depth: Int): Map<String, Any?> {
            val action = string(event, "action")
            val out = linkedMapOf<String, Any?>("action" to action)
            when (action) {
                "show_text" -> out["value"] = component(event["value"] ?: fail("Missing hover text"), depth + 1)
                "show_item" -> {
                    val id = identifier(event["id"]).let { if (renamed) ComponentFixer.item(it) else it }
                    if (id == "minecraft:air") fail("show_item can not show air")
                    val count = event["count"]?.let { (it as? Number)?.toInt() ?: fail("Invalid count") } ?: 1
                    if (count !in 1..99) fail("Item count out of range $count")
                    out["id"] = id
                    out["count"] = count
                    if (checkReferences) {
                        NbtComponents.itemReferences(event, registries, reference, registryAccess)
                    } else {
                        known("item", id) { ItemDefaultsTable[it] != null || registries?.item?.get(it) != null }
                    }
                    for (key in (event["components"] as? Map<*, *>)?.keys.orEmpty()) {
                        val type = identifier(key.toString().removePrefix("!"))
                        known("persistent component type", type) { type in ItemComponentCodecs.CODECS && ComponentDataForm.hasDataForm(type) }
                    }
                    event["components"]?.let { components ->
                        // Collected references resolve once the registries being received are bound, never against the ones they replace.
                        out["components"] = reference?.let { DataFormCodec.deferReferences(it) { NbtComponents.checkItemComponents(components, null, true) } } ?: NbtComponents.checkItemComponents(components, registries, registryAccess)
                    }
                }

                "show_entity" -> {
                    val id = identifier(event["id"]).let { if (renamed) EntityDataFixer.type(it) else it }
                    out["id"] = id
                    if (checkReferences) {
                        NbtComponents.entityReference(event["id"], registries, reference, registryAccess)
                    } else {
                        known("entity type", id) { it in EntityTypeTable.entries || registries?.entityType?.get(it) != null }
                    }
                    out["uuid"] = uuid(event["uuid"], true)
                    event["name"]?.let { out["name"] = component(it, depth + 1) }
                }

                else -> fail("Unknown hover action $action")
            }
            return out
        }
    }
}
