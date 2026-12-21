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

import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import java.net.URI

/** Validates NBT text components; registry-bound references are reported to [reference] or fail unless [registryAccess] is true. */
object NbtComponents {

    /** Decodes [tag] once, checking its registry references on the way; [dialog], when given, decodes every `show_dialog` value. */
    fun of(tag: Any?, translator: Translator?, registries: Registries?, reference: ((String, String) -> Unit)? = null, registryAccess: Boolean = registries != null, dialog: ((Any) -> Unit)? = null): ChatComponent {
        val tree = TextComponentDecoder.decodeChecked(tag, registryAccess, registries.takeIf { reference == null }, reference = reference, dialog = dialog)
        return ChatComponent.ofTree(tree, translator, null, restricted = true)
    }

    fun validate(tag: Any?, registries: Registries?, reference: ((String, String) -> Unit)? = null, registryAccess: Boolean = false) {
        when (tag) {
            is String -> Unit
            is List<*> -> tag.forEach { validate(it, registries, reference, registryAccess) }
            is Map<*, *> -> validateComponent(tag, registries, reference, registryAccess)
            else -> throw IllegalArgumentException("Invalid text component: $tag")
        }
    }

    /** The codec shape of protocol/item-components `Text components` 1 to 7: forms, content selection, field types and style values. */
    fun requireDecodable(tag: Any?, dialogValidator: ((Any?) -> Unit)? = null) {
        when (tag) {
            is String -> Unit
            is List<*> -> {
                require(tag.isNotEmpty()) { "List must have contents" }
                tag.forEach { requireDecodable(it, dialogValidator) }
            }

            is Map<*, *> -> requireComponent(tag, dialogValidator)
            else -> throw IllegalArgumentException("Not a text component: $tag")
        }
    }

    private fun requireComponent(map: Map<*, *>, dialogValidator: ((Any?) -> Unit)?) {
        val declared = map["type"]
        if (declared != null && (declared !is String || declared !in TextComponentDecoder.CONTENTS)) throw IllegalArgumentException("Unknown content type: $declared")
        val type = TextComponentDecoder.contentType(map) ?: throw IllegalArgumentException(if (declared != null) "Unknown content type: $declared" else "No matching codec found")
        if (declared != null) {
            requireContent(type, map, dialogValidator)
        } else {
            var current = type
            var error: Exception? = null
            while (true) {
                try {
                    requireContent(current, map, dialogValidator)
                    break
                } catch (exception: Exception) {
                    if (current == "nbt" && "source" in map || current == "object" && "object" in map) throw exception
                    error = exception
                    current = nextContentType(map, current) ?: throw IllegalArgumentException("No matching codec found", error)
                }
            }
        }
        map["extra"]?.let {
            require(it is List<*> && it.isNotEmpty()) { "Invalid extra: $it" }
            it.forEach { requireDecodable(it, dialogValidator) }
        }
        requireStyle(map, dialogValidator = dialogValidator)
    }

    private fun requireContent(type: String, map: Map<*, *>, dialogValidator: ((Any?) -> Unit)?) {
        when (type) {
            "text" -> string(map, "text")
            "translatable" -> translatable(map, dialogValidator)
            "keybind" -> string(map, "keybind")
            "score" -> score(map)
            "selector" -> selector(map, dialogValidator)
            "nbt" -> nbt(map)
            "object" -> objectContent(map, dialogValidator)
        }
    }

    private fun nextContentType(map: Map<*, *>, after: String): String? {
        val contents = TextComponentDecoder.CONTENTS
        for (index in contents.indexOf(after) + 1 until contents.size) {
            val candidate = contents[index]
            if (present(candidate, map)) return candidate
        }
        return null
    }

    private fun present(type: String, map: Map<*, *>): Boolean = when (type) {
        "text" -> "text" in map
        "translatable" -> "translate" in map
        "object" -> "object" in map || "sprite" in map || "player" in map
        else -> type in map
    }

    private fun string(map: Map<*, *>, key: String): String = map[key] as? String ?: throw IllegalArgumentException("Not a string: $key")

    private fun translatable(map: Map<*, *>, dialogValidator: ((Any?) -> Unit)?) {
        string(map, "translate")
        val with = map["with"] ?: return
        require(with is List<*>) { "Not a list: with" }
        for (argument in with) if (argument !is Number) requireDecodable(argument, dialogValidator)
    }

    private fun score(map: Map<*, *>) {
        val score = map["score"] as? Map<*, *> ?: throw IllegalArgumentException("Not a map: score")
        string(score, "name")
        string(score, "objective")
    }

    private fun selector(map: Map<*, *>, dialogValidator: ((Any?) -> Unit)?) {
        string(map, "selector")
        map["separator"]?.let { requireDecodable(it, dialogValidator) }
    }

    private fun nbt(map: Map<*, *>) {
        string(map, "nbt")
        require(!(map["interpret"].isTrue() && map["plain"].isTrue())) { "interpret and plain cannot both be true" }
        when (val source = map["source"]) {
            null -> string(map, listOf("entity", "block", "storage").firstOrNull { it in map } ?: throw IllegalArgumentException("No nbt source"))
            "entity", "block", "storage" -> string(map, source as String)
            else -> throw IllegalArgumentException("Unknown nbt source: $source")
        }
    }

    private fun Any?.isTrue() = this is Number && toDouble() != 0.0

    private fun objectContent(map: Map<*, *>, dialogValidator: ((Any?) -> Unit)?) {
        when (map["object"] ?: if ("sprite" in map) "atlas" else "player") {
            "atlas" -> string(map, "sprite")
            "player" -> require("player" in map) { "No key player" }
            else -> throw IllegalArgumentException("Unknown object type: ${map["object"]}")
        }
        map["fallback"]?.let { requireDecodable(it, dialogValidator) }
    }

    fun requireStyle(map: Map<*, *>, reference: ((String, String) -> Unit)? = null, registries: Registries? = null, registryAccess: Boolean = true, dialogValidator: ((Any?) -> Unit)? = null) {
        map["color"]?.let { color ->
            require(color is String && (color in NAMED_COLORS || color.startsWith("#") && hexColor(color.substring(1)) != null)) { "Invalid color name: $color" }
        }
        map["shadow_color"]?.let { TextComponentDecoder.shadowColor(it) }
        for (key in listOf("bold", "italic", "underlined", "strikethrough", "obfuscated")) {
            map[key]?.let { require(it is Number || it is Boolean) { "Not a boolean: $key" } }
        }
        map["insertion"]?.let { require(it is String) { "Not a string: insertion" } }
        map["font"]?.let { font ->
            require(font is String) { "Not a string: font" }
            identifier(font)
        }
        map["click_event"]?.let { requireClickEvent(it, registries, reference, registryAccess, dialogValidator) }
        map["hover_event"]?.let { requireHoverEvent(it, registries, reference, registryAccess) }
    }

    private fun requireClickEvent(value: Any?, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean, dialogValidator: ((Any?) -> Unit)? = null) {
        val event = value as? Map<*, *> ?: throw IllegalArgumentException("Invalid click event")
        val action = event["action"] as? String ?: throw IllegalArgumentException("Invalid click event")
        when (action) {
            "open_file" -> throw IllegalArgumentException("open_file is never allowed")
            "open_url" -> {
                val url = event["url"] as? String ?: throw IllegalArgumentException("Missing url")
                val uri = try { URI(url) } catch (error: Exception) { throw IllegalArgumentException("Invalid url", error) }
                require(uri.scheme?.lowercase() in setOf("http", "https")) { "Invalid url scheme" }
            }

            "run_command", "suggest_command" -> {
                val command = event["command"] as? String ?: throw IllegalArgumentException("Missing command")
                require(command.all { it.code >= 0x20 && it.code != 0x7F && it.code != 0xA7 }) { "Invalid command character" }
            }

            "change_page" -> require(((event["page"] as? Number)?.toInt() ?: 0) >= 1) { "Page must be at least 1" }
            "copy_to_clipboard" -> require(event["value"] is String) { "Missing clipboard value" }
            "custom" -> requireIdentifier(event["id"], "custom action id")
            "show_dialog" -> {
                val dialog = event["dialog"] ?: throw IllegalArgumentException("Missing dialog")
                if (dialog is String) checkReference("dialog", dialog, registries, reference, registryAccess) { _, _ -> true }
                else require(dialog is Map<*, *>) { "Invalid dialog" }
                dialogValidator?.invoke(dialog)
            }

            else -> throw IllegalArgumentException("Unknown click action $action")
        }
    }

    /** Checks a show_item component patch as component data; without [registryAccess], every registry-bound reference or reference set fails. */
    fun checkItemComponents(components: Any?, registries: Registries?, registryAccess: Boolean): Map<*, *> {
        try {
            DataFormCodec.patch(components, registries, registryAccess)
        } catch (error: ClassCastException) {
            throw IllegalArgumentException("Invalid show_item components", error)
        }
        return components as Map<*, *>
    }

    private fun requireHoverEvent(value: Any?, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean) {
        val event = value as? Map<*, *> ?: throw IllegalArgumentException("Invalid hover event")
        when (val action = event["action"]) {
            "show_text" -> validate(event["contents"] ?: event["value"] ?: throw IllegalArgumentException("Missing hover text"), registries, reference, registryAccess)
            "show_item" -> {
                val item = event["contents"] ?: event["value"] ?: event
                require(item is Map<*, *>) { "Invalid show_item" }
                scanItem(item, registries, reference, registryAccess)
                item["count"]?.let { count ->
                    require(count is Number && count.toInt() in 1..99) { "Invalid show_item count $count" }
                }
                // Collected references resolve once the registries being received are bound, never against the ones they replace.
                item["components"]?.let { components ->
                    if (reference == null) checkItemComponents(components, registries, registryAccess) else DataFormCodec.deferReferences(reference) { checkItemComponents(components, null, true) }
                }
            }

            "show_entity" -> {
                checkReference("entity_type", event["id"] ?: throw IllegalArgumentException("Missing entity id"), registries, reference, registryAccess) { registries, id -> registries.entityType[id] }
                val uuid = event["uuid"] ?: throw IllegalArgumentException("Missing entity uuid")
                if (uuid is String) {
                    runCatching { java.util.UUID.fromString(uuid) }.getOrElse { throw IllegalArgumentException("Invalid uuid $uuid") }
                } else if (uuid is IntArray) {
                    require(uuid.size == 4) { "Invalid uuid ${uuid.contentToString()}" }
                } else {
                    require(uuid is List<*> && uuid.size == 4 && uuid.all { it is Number }) { "Invalid uuid $uuid" }
                }
                event["name"]?.let { validate(it, registries, reference, registryAccess) }
            }

            else -> throw IllegalArgumentException("Unknown hover action $action")
        }
    }

    private fun hexColor(text: String): Int? = text.toIntOrNull(16)?.takeIf { it in 0..0xFFFFFF }

    private val NAMED_COLORS = setOf("black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white")

    private fun validateComponent(component: Map<*, *>, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean) {
        requireStyle(component, reference, registries, registryAccess)
        component["hoverEvent"]?.let { hover -> requireHoverEvent(hover, registries, reference, registryAccess) }
        component["clickEvent"]?.let { click -> requireClickEvent(click, registries, reference, registryAccess) }
        for (key in listOf("extra", "with")) {
            val value = component[key] ?: continue
            val list = value as? List<*> ?: throw IllegalArgumentException("Invalid text component $key")
            list.forEach { if (key == "extra" || it !is Number) validate(it, registries, reference, registryAccess) }
        }
        val type = TextComponentDecoder.contentType(component)
        if (type == "selector") component["separator"]?.let { validate(it, registries, reference, registryAccess) }
        if (type == "object") component["fallback"]?.let { if (it is Map<*, *> || it is List<*>) validate(it, registries, reference, registryAccess) }
    }

    /** The registry references of a hover show_item template: its item id and the ids its components name. */
    internal fun itemReferences(item: Map<*, *>, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean) = scanItem(item, registries, reference, registryAccess)

    internal fun entityReference(id: Any?, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean) {
        checkReference("entity_type", id ?: throw IllegalArgumentException("Missing entity id"), registries, reference, registryAccess) { registries, entry -> registries.entityType[entry] }
    }

    private fun scanItem(item: Map<*, *>, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean) {
        val id = item["id"] ?: throw IllegalArgumentException("Missing item id")
        val identifier = identifier(id)
        require(identifier != "minecraft:air") { "show_item can not show air" }
        checkReference("item", identifier, registries, reference, registryAccess) { registries, entry -> registries.item[entry] }
        scanComponents(item["components"], registries, reference, registryAccess)
    }

    private fun scanComponents(components: Any?, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean) {
        val map = components as? Map<*, *> ?: return
        for ((key, value) in map) {
            when (key.toString().removePrefix("minecraft:")) {
                "enchantments", "stored_enchantments" -> when (value) {
                    is Map<*, *> -> for (name in value.keys) checkReference("enchantment", name, registries, reference, registryAccess) { registries, entry -> registries.enchantment[entry] }
                    is List<*> -> for (name in value) if (name !is Number) checkReference("enchantment", name, registries, reference, registryAccess) { registries, entry -> registries.enchantment[entry] }
                }

                "can_break", "can_place_on" -> scanBlockPredicate(value, registries, reference, registryAccess)
            }
        }
    }

    private fun scanBlockPredicate(value: Any?, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean) {
        when (value) {
            is String -> checkReference("block", value, registries, reference, registryAccess) { registries, entry -> registries.block[entry] }
            is List<*> -> value.forEach { scanBlockPredicate(it, registries, reference, registryAccess) }
            is Map<*, *> -> {
                value["blocks"]?.let { scanBlockPredicate(it, registries, reference, registryAccess) }
                value["predicates"]?.let { if (it is List<*>) it.forEach { child -> scanBlockPredicate(child, registries, reference, registryAccess) } }
                value["predicate"]?.let { scanBlockPredicate(it, registries, reference, registryAccess) }
                value["match"]?.let { scanBlockPredicate(it, registries, reference, registryAccess) }
            }
        }
    }

    private val DIRECT_REGISTRIES = setOf("item", "entity_type")

    private fun checkReference(registry: String, value: Any?, registries: Registries?, reference: ((String, String) -> Unit)?, registryAccess: Boolean, lookup: (Registries, ResourceLocation) -> Any?) {
        val text = value as? String ?: throw IllegalArgumentException("Expected $registry identifier: $value")
        val tag = text.startsWith("#")
        val id = identifier(if (tag) text.substring(1) else text)
        if (reference != null) {
            reference(registry, if (tag) "#$id" else id)
            return
        }
        if (!registryAccess) {
            if (registry in DIRECT_REGISTRIES && !tag) {
                if (registries != null) require(lookup(registries, ResourceLocation.of(id)) != null) { "Unknown $registry: $id" }
                return
            }
            throw IllegalArgumentException("Registry-bound $registry reference ${if (tag) "#$id" else id}")
        }
        if (registries == null || tag) return
        when (registry) {
            "item", "entity_type", "enchantment", "block" -> require(lookup(registries, ResourceLocation.of(id)) != null) { "Unknown $registry: $id" }
        }
    }

    private fun identifier(value: Any?): String {
        val text = value as? String ?: throw IllegalArgumentException("Expected identifier: $value")
        val identifier = try { ResourceLocationUtil.identifier(text) } catch (error: IllegalArgumentException) { throw IllegalArgumentException("Invalid identifier: $text", error) }
        require(identifier.path.isNotEmpty()) { "Invalid identifier: $text" }
        return identifier.toString()
    }

    private fun requireIdentifier(value: Any?, field: String) {
        if (value == null) throw IllegalArgumentException("Missing $field")
        identifier(value)
    }
}
