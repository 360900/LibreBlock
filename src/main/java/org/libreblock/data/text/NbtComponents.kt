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
import org.libreblock.data.registries.registries.Registries

/** Validates NBT text components; registry-bound references fail unless [registryAccess] is true. */
object NbtComponents {

    fun of(tag: Any?, translator: Translator?, registries: Registries?, registryAccess: Boolean = false): ChatComponent {
        validate(tag, registries, registryAccess)
        return ChatComponent.ofTree(tag, translator, null, restricted = true)
    }

    fun validate(tag: Any?, registries: Registries?, registryAccess: Boolean = false) {
        when (tag) {
            is String -> Unit
            is List<*> -> tag.forEach { validate(it, registries, registryAccess) }
            is Map<*, *> -> validateComponent(tag, registries, registryAccess)
            else -> throw IllegalArgumentException("Invalid text component: $tag")
        }
    }

    /** The codec shape of protocol/item-components `Text components` 1 to 7: forms, content selection, field types and style values. */
    fun requireDecodable(tag: Any?) {
        when (tag) {
            is String -> Unit
            is List<*> -> {
                require(tag.isNotEmpty()) { "List must have contents" }
                tag.forEach(::requireDecodable)
            }

            is Map<*, *> -> requireComponent(tag)
            else -> throw IllegalArgumentException("Not a text component: $tag")
        }
    }

    private fun requireComponent(map: Map<*, *>) {
        when (val type = map["type"]) {
            null -> when {
                "text" in map -> string(map, "text")
                "translate" in map -> translatable(map)
                "keybind" in map -> string(map, "keybind")
                "score" in map -> score(map)
                "selector" in map -> selector(map)
                "nbt" in map -> nbt(map)
                "object" in map || "sprite" in map || "player" in map -> objectContent(map)
                else -> throw IllegalArgumentException("No matching codec found")
            }

            "text" -> string(map, "text")
            "translatable" -> translatable(map)
            "keybind" -> string(map, "keybind")
            "score" -> score(map)
            "selector" -> selector(map)
            "nbt" -> nbt(map)
            "object" -> objectContent(map)
            else -> throw IllegalArgumentException("Unknown content type: $type")
        }
        map["extra"]?.let {
            require(it is List<*> && it.isNotEmpty()) { "Invalid extra: $it" }
            it.forEach(::requireDecodable)
        }
        requireStyle(map)
    }

    private fun string(map: Map<*, *>, key: String): String = map[key] as? String ?: throw IllegalArgumentException("Not a string: $key")

    private fun translatable(map: Map<*, *>) {
        string(map, "translate")
        val with = map["with"] ?: return
        require(with is List<*>) { "Not a list: with" }
        for (argument in with) if (argument !is Number) requireDecodable(argument)
    }

    private fun score(map: Map<*, *>) {
        val score = map["score"] as? Map<*, *> ?: throw IllegalArgumentException("Not a map: score")
        string(score, "name")
        string(score, "objective")
    }

    private fun selector(map: Map<*, *>) {
        string(map, "selector")
        map["separator"]?.let(::requireDecodable)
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

    private fun objectContent(map: Map<*, *>) {
        when (map["object"] ?: if ("sprite" in map) "atlas" else "player") {
            "atlas" -> string(map, "sprite")
            "player" -> require("player" in map) { "No key player" }
            else -> throw IllegalArgumentException("Unknown object type: ${map["object"]}")
        }
        map["fallback"]?.let(::requireDecodable)
    }

    fun requireStyle(map: Map<*, *>) {
        map["color"]?.let { color ->
            require(color is String && (color in NAMED_COLORS || color.startsWith("#") && hexColor(color.substring(1)) != null)) { "Invalid color name: $color" }
        }
        for (key in listOf("bold", "italic", "underlined", "strikethrough", "obfuscated")) {
            map[key]?.let { require(it is Number) { "Not a boolean: $key" } }
        }
        map["insertion"]?.let { require(it is String) { "Not a string: insertion" } }
        map["font"]?.let { require(it is String) { "Not a string: font" } }
        map["click_event"]?.let { require(it is Map<*, *> && it["action"] is String) { "Invalid click event" } }
        map["hover_event"]?.let { require(it is Map<*, *> && it["action"] is String) { "Invalid hover event" } }
    }

    private fun hexColor(text: String): Int? = text.toIntOrNull(16)?.takeIf { it in 0..0xFFFFFF }

    private val NAMED_COLORS = setOf("black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white")

    private fun validateComponent(component: Map<*, *>, registries: Registries?, registryAccess: Boolean) {
        val hover = component["hover_event"] ?: component["hoverEvent"]
        if (hover != null) {
            val event = hover as? Map<*, *> ?: throw IllegalArgumentException("Invalid hover event")
            when (event["action"]?.toString()) {
                "show_item" -> scanItem((event["contents"] ?: event["value"] ?: event) as? Map<*, *>, registries, registryAccess)
                "show_text" -> validate(event["contents"] ?: event["value"], registries, registryAccess)
                "show_entity" -> {
                    event["id"]?.toString()?.let { id ->
                        if (registries != null && registries.entityType[ResourceLocation.of(id)] == null) {
                            throw IllegalArgumentException("Unknown entity type: $id")
                        }
                    }
                    event["name"]?.let { validate(it, registries, registryAccess) }
                }
            }
        }
        val click = component["click_event"] ?: component["clickEvent"]
        if (click != null) {
            val event = click as? Map<*, *> ?: throw IllegalArgumentException("Invalid click event")
            if (event["action"]?.toString() == "show_dialog") {
                val dialog = event["dialog"] ?: throw IllegalArgumentException("Missing dialog")
                if (!registryAccess && dialog !is Map<*, *>) throw IllegalArgumentException("Registry-bound dialog reference")
            }
        }
        for (key in listOf("extra", "with")) {
            val value = component[key] ?: continue
            val list = value as? List<*> ?: throw IllegalArgumentException("Invalid text component $key")
            list.forEach { if (key == "extra" || it !is Number) validate(it, registries, registryAccess) }
        }
        component["separator"]?.let { validate(it, registries, registryAccess) }
        component["fallback"]?.let { if (it is Map<*, *> || it is List<*>) validate(it, registries, registryAccess) }
    }

    private fun scanItem(item: Map<*, *>?, registries: Registries?, registryAccess: Boolean) {
        if (item == null) return
        item["id"]?.toString()?.let { id ->
            if (registries != null && registries.item[ResourceLocation.of(id)] == null) {
                throw IllegalArgumentException("Unknown item: $id")
            }
        }
        item["components"]?.let { scanComponents(it, registries, registryAccess) }
    }

    private fun scanComponents(components: Any?, registries: Registries?, registryAccess: Boolean) {
        val map = components as? Map<*, *> ?: throw IllegalArgumentException("Invalid item components")
        if (registryAccess) return
        for ((key, value) in map) {
            when (key) {
                "minecraft:enchantments", "minecraft:stored_enchantments" -> {
                    if (value is Map<*, *> && value.isNotEmpty()) throw IllegalArgumentException("Registry-bound enchantment reference")
                    if (value is Collection<*> && value.isNotEmpty()) throw IllegalArgumentException("Registry-bound enchantment reference")
                }

                "minecraft:can_break", "minecraft:can_place_on" -> {
                    if (hasBlockReference(value)) throw IllegalArgumentException("Registry-bound block reference")
                }
            }
        }
    }

    private fun hasBlockReference(value: Any?): Boolean {
        return when (value) {
            is String -> true
            is List<*> -> value.isNotEmpty()
            is Map<*, *> -> {
                val blocks = value["blocks"] ?: value["block_predicates"]
                blocks != null && ((blocks is Collection<*> && blocks.isNotEmpty()) || blocks is String || blocks is Map<*, *>)
            }

            else -> false
        }
    }
}
