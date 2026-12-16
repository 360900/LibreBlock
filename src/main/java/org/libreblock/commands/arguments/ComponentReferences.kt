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

package org.libreblock.commands.arguments

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/**
 * Registry references inside component and partial predicate values (other/gaps-6 statement 10, Open questions 4):
 * LibreBlock looks every element up in the filtered view, except the item ids of item stack templates, which use the full registry.
 * Tags are never filtered. Values of an unexpected shape are left to the other checks.
 */
class ComponentReferences(private val registries: CommandRegistryView) {
    class Invalid(message: String) : Exception(message)

    private fun id(value: Any?) = (value as? String)?.let { runCatching { ResourceLocation.of(it) }.getOrNull() }

    private fun element(registry: ResourceLocation, value: Any?, full: Boolean = false) {
        val id = id(value) ?: return
        if (!registries.hasLookupRegistry(registry)) return
        if (id !in if (full) registries.fullElementIds(registry) else registries.elementIds(registry)) throw Invalid("Unknown registry key in $registry: $id")
    }

    private fun holders(registry: ResourceLocation, value: Any?) {
        when (value) {
            is String -> if (!value.startsWith("#")) element(registry, value)
            is List<*> -> value.forEach { element(registry, it) }
        }
    }

    private fun Any?.map() = this as? Map<*, *>
    private fun Any?.list() = this as? List<*> ?: emptyList<Any?>()

    private fun template(value: Any?) {
        if (value is String) return element(ITEM, value, full = true)
        val map = value.map() ?: return
        element(ITEM, map["id"], full = true)
        patch(map["components"])
    }

    private fun patch(value: Any?) {
        for ((key, entry) in value.map() ?: return) {
            val name = key as? String ?: continue
            if (name.startsWith("!")) continue
            component(id(name) ?: continue, entry ?: continue)
        }
    }

    private fun effect(value: Any?) = element(MOB_EFFECT, value.map()?.get("id"))

    private fun consumeEffect(value: Any?) {
        val map = value.map() ?: return
        when (id(map["type"])) {
            APPLY_EFFECTS -> map["effects"].list().forEach(::effect)
            REMOVE_EFFECTS -> holders(MOB_EFFECT, map["effects"])
        }
    }

    private fun blockPredicate(value: Any?) {
        val map = value.map() ?: return
        holders(BLOCK, map["blocks"])
        predicates(map)
    }

    private fun itemPredicate(value: Any?) {
        val map = value.map() ?: return
        holders(ITEM, map["items"])
        predicates(map)
    }

    private fun predicates(map: Map<*, *>) {
        for ((key, entry) in map["components"].map() ?: emptyMap<Any?, Any?>()) component(id(key) ?: continue, entry ?: continue)
        for ((key, entry) in map["predicates"].map() ?: emptyMap<Any?, Any?>()) predicate(id(key) ?: continue, entry ?: continue)
    }

    private fun collection(value: Any?, test: (Any?) -> Unit) {
        val map = value.map() ?: return
        map["contains"].list().forEach(test)
        map["count"].list().forEach { test(it.map()?.get("test")) }
    }

    /** Checks the references of the data form [value] of component [id]. */
    fun component(id: ResourceLocation, value: Any) {
        when (id.toString()) {
            "minecraft:can_place_on", "minecraft:can_break" -> if (value is List<*>) value.forEach(::blockPredicate) else blockPredicate(value)
            "minecraft:tool" -> value.map()?.get("rules").list().forEach { holders(BLOCK, it.map()?.get("blocks")) }
            "minecraft:repairable" -> holders(ITEM, value.map()?.get("items"))
            "minecraft:equippable" -> holders(ENTITY_TYPE, value.map()?.get("allowed_entities"))
            "minecraft:mob_visibility" -> holders(ENTITY_TYPE, value.map()?.get("targeting_entity_types"))
            "minecraft:consumable" -> value.map()?.get("on_consume_effects").list().forEach(::consumeEffect)
            "minecraft:death_protection" -> value.map()?.get("death_effects").list().forEach(::consumeEffect)
            "minecraft:potion_contents" -> if (value is String) element(POTION, value) else value.map()?.let {
                element(POTION, it["potion"])
                it["custom_effects"].list().forEach(::effect)
            }
            "minecraft:suspicious_stew_effects" -> value.list().forEach(::effect)
            "minecraft:enchantments", "minecraft:stored_enchantments" -> value.map()?.keys?.forEach { element(ENCHANTMENT, it) }
            "minecraft:debug_stick_state" -> value.map()?.keys?.forEach { element(BLOCK, it) }
            "minecraft:entity_data" -> element(ENTITY_TYPE, value.map()?.get("id"))
            "minecraft:bees" -> value.list().forEach { element(ENTITY_TYPE, it.map()?.get("entity_data").map()?.get("id")) }
            "minecraft:lock" -> itemPredicate(value)
            "minecraft:use_remainder", "minecraft:sulfur_cube_content" -> template(value)
            "minecraft:charged_projectiles", "minecraft:bundle_contents" -> value.list().forEach(::template)
            "minecraft:pot_decorations" -> value.map()?.values?.forEach(::template)
            "minecraft:container" -> value.list().forEach { template(it.map()?.get("item")) }
        }
    }

    /** Checks the references of the partial predicate [value] of predicate type [id]. */
    fun predicate(id: ResourceLocation, value: Any) {
        when (id.toString()) {
            "minecraft:potion_contents" -> value.map()?.let { map ->
                holders(POTION, map["potions"])
                collection(map["effects"]) { effects -> effects.map()?.keys?.forEach { element(MOB_EFFECT, it) } }
            }
            "minecraft:container", "minecraft:bundle_contents" -> collection(value.map()?.get("items"), ::itemPredicate)
        }
    }

    companion object {
        private val ITEM = CommandRegistryView.ITEM_REGISTRY
        private val BLOCK = CommandRegistryView.BLOCK_REGISTRY
        private val ENTITY_TYPE = CommandRegistryView.ENTITY_TYPE_REGISTRY
        private val POTION = minecraft("potion")
        private val MOB_EFFECT = minecraft("mob_effect")
        private val ENCHANTMENT = minecraft("enchantment")
        private val APPLY_EFFECTS = minecraft("apply_effects")
        private val REMOVE_EFFECTS = minecraft("remove_effects")

        /** The error text of the references of component [id], null when they all resolve. */
        fun component(registries: CommandRegistryView, id: ResourceLocation, value: Any): String? = try {
            ComponentReferences(registries).component(id, value)
            null
        } catch (error: Invalid) {
            error.message
        }

        fun predicate(registries: CommandRegistryView, id: ResourceLocation, value: Any): String? = try {
            ComponentReferences(registries).predicate(id, value)
            null
        } catch (error: Invalid) {
            error.message
        }
    }
}
