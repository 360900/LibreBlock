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

/** NBT text components in a state without registry access. */
object NbtComponents {

    fun of(tag: Any?, translator: Translator?, registries: Registries?): ChatComponent {
        validate(tag, registries)
        return ChatComponent.ofTree(tag, translator, null, restricted = true)
    }

    fun validate(tag: Any?, registries: Registries?) {
        when (tag) {
            is String -> Unit
            is List<*> -> tag.forEach { validate(it, registries) }
            is Map<*, *> -> validateComponent(tag, registries)
            else -> throw IllegalArgumentException("Invalid text component: $tag")
        }
    }

    private fun validateComponent(component: Map<*, *>, registries: Registries?) {
        val hover = component["hover_event"] ?: component["hoverEvent"]
        if (hover != null) {
            val event = hover as? Map<*, *> ?: throw IllegalArgumentException("Invalid hover event")
            when (event["action"]?.toString()) {
                "show_item" -> scanItem((event["contents"] ?: event["value"] ?: event) as? Map<*, *>, registries)
                "show_text" -> validate(event["contents"] ?: event["value"], registries)
                "show_entity" -> event["id"]?.toString()?.let { id ->
                    if (registries != null && registries.entityType[ResourceLocation.of(id)] == null) {
                        throw IllegalArgumentException("Unknown entity type: $id")
                    }
                }
            }
        }
        for (key in listOf("extra", "with")) {
            val value = component[key] ?: continue
            val list = value as? List<*> ?: throw IllegalArgumentException("Invalid text component $key")
            list.forEach { validate(it, registries) }
        }
    }

    private fun scanItem(item: Map<*, *>?, registries: Registries?) {
        if (item == null) return
        item["id"]?.toString()?.let { id ->
            if (registries != null && registries.item[ResourceLocation.of(id)] == null) {
                throw IllegalArgumentException("Unknown item: $id")
            }
        }
        scanComponents(item["components"], registries)
    }

    private fun scanComponents(components: Any?, registries: Registries?) {
        val map = components as? Map<*, *> ?: return
        for ((key, value) in map) {
            when (key) {
                "minecraft:enchantments", "minecraft:stored_enchantments" -> {
                    if (value is Map<*, *> && value.isNotEmpty()) throw IllegalArgumentException("Registry-bound enchantment reference")
                    if (value is List<*> && value.isNotEmpty()) throw IllegalArgumentException("Registry-bound enchantment reference")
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
