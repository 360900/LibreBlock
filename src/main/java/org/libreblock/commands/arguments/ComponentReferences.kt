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
            is String -> if (value.startsWith("#")) tag(registry, value.substring(1)) else element(registry, value)
            is List<*> -> value.forEach { element(registry, it) }
        }
    }

    private fun tag(registry: ResourceLocation, value: String) {
        val tag = id(value) ?: return
        if (!registries.hasTagInParseGetters(registry, tag)) throw Invalid("Unknown tag in $registry: $tag")
    }

    private fun Any?.map() = this as? Map<*, *>
    private fun Any?.list() = this as? List<*> ?: emptyList<Any?>()

    private fun template(value: Any?) {
        if (value is String) return element(ITEM, value, full = true)
        val map = value.map() ?: return
        element(ITEM, map["id"], full = true)
        patch(map["components"])
    }

    fun patch(value: Any?) {
        for ((key, entry) in value.map() ?: return) {
            val name = key as? String ?: continue
            if (name.startsWith("!")) continue
            component(id(name) ?: continue, entry ?: continue)
        }
    }

    /** The dialogs and components the text [value] names, at any depth. */
    fun text(value: Any?) {
        if (value is List<*>) return value.forEach(::text)
        val map = value.map() ?: return
        style(map)
        map["extra"].list().forEach(::text)
        map["with"].list().forEach(::text)
        if ("selector" in map || "nbt" in map) text(map["separator"])
        if ("object" in map || "sprite" in map || "player" in map) text(map["fallback"])
    }

    fun style(map: Map<*, *>) {
        map["click_event"].map()?.let { if (it["action"] == "show_dialog") element(DIALOG, it["dialog"]) }
        val hover = map["hover_event"].map() ?: return
        when (hover["action"]) {
            "show_text" -> text(hover["value"])
            "show_item" -> patch(hover["components"])
            "show_entity" -> text(hover["name"])
        }
    }

    /** A registry entry given by id or inline, with a description. */
    private fun described(registry: ResourceLocation, value: Any?) {
        element(registry, value)
        text(value.map()?.get("description"))
    }

    private fun page(value: Any?) {
        val map = value.map()
        if (map == null || "raw" !in map) return text(value)
        text(map["raw"])
        text(map["filtered"])
    }

    private fun effect(value: Any?) = element(MOB_EFFECT, value.map()?.get("id"))

    private fun consumeEffect(value: Any?) {
        val map = value.map() ?: return
        when (id(map["type"])) {
            APPLY_EFFECTS -> map["effects"].list().forEach(::effect)
            REMOVE_EFFECTS -> holders(MOB_EFFECT, map["effects"])
        }
    }

    fun blockPredicate(value: Any?) {
        val map = value.map() ?: return
        holders(BLOCK, map["blocks"])
        predicates(map)
    }

    fun itemPredicate(value: Any?) {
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
            "minecraft:block_entity_data" -> element(BLOCK_ENTITY_TYPE, value.map()?.get("id"))
            "minecraft:custom_name", "minecraft:item_name", "minecraft:lore" -> text(value)
            "minecraft:written_book_content" -> value.map()?.get("pages").list().forEach(::page)
            "minecraft:sign_text_front", "minecraft:sign_text_back" -> text(value.map()?.get("messages"))
            "minecraft:damage_type" -> element(DAMAGE_TYPE, value)
            "minecraft:damage_resistant" -> holders(DAMAGE_TYPE, value.map()?.get("types"))
            "minecraft:blocks_attacks" -> value.map()?.let { map ->
                holders(DAMAGE_TYPE, map["bypassed_by"])
                map["damage_reductions"].list().forEach { holders(DAMAGE_TYPE, it.map()?.get("type")) }
            }
            "minecraft:attribute_modifiers" -> value.list().forEach { modifier ->
                element(ATTRIBUTE, modifier.map()?.get("type"))
                text(modifier.map()?.get("display").map()?.get("value"))
            }
            "minecraft:trim" -> value.map()?.let {
                described(TRIM_MATERIAL, it["material"])
                described(TRIM_PATTERN, it["pattern"])
            }
            "minecraft:provides_trim_material" -> described(TRIM_MATERIAL, value)
            "minecraft:instrument" -> described(INSTRUMENT, value)
            "minecraft:jukebox_playable" -> element(JUKEBOX_SONG, value)
            "minecraft:banner_patterns" -> value.list().forEach { element(BANNER_PATTERN, it.map()?.get("pattern")) }
            "minecraft:provides_banner_patterns" -> holders(BANNER_PATTERN, value)
            "minecraft:map_decorations" -> value.map()?.values?.forEach { element(MAP_DECORATION_TYPE, it.map()?.get("type")) }
            "minecraft:block_transformer" -> element(BLOCK_TRANSFORMER, value)
            "minecraft:dispense_behavior" -> {
                element(DISPENSE_BEHAVIOR, value)
                value.list().forEach { element(BLOCK_TRANSFORMER, it.map()?.get("transformer")) }
            }
            "minecraft:lock" -> itemPredicate(value)
            "minecraft:use_remainder", "minecraft:sulfur_cube_content" -> template(value)
            "minecraft:charged_projectiles", "minecraft:bundle_contents" -> value.list().forEach(::template)
            "minecraft:pot_decorations" -> value.map()?.values?.forEach(::template)
            "minecraft:container" -> value.list().forEach { template(it.map()?.get("item")) }
            else -> VARIANTS[id]?.let { element(it, value) }
        }
    }

    /** Checks the references of the partial predicate [value] of predicate type [id]. */
    fun predicate(id: ResourceLocation, value: Any) {
        when (id.toString()) {
            "minecraft:potion_contents" -> value.map()?.let { map ->
                holders(POTION, map["potions"])
                collection(map["effects"]) { effects -> effects.map()?.keys?.forEach { element(MOB_EFFECT, it) } }
            }
            "minecraft:enchantments", "minecraft:stored_enchantments" -> value.list().forEach { holders(ENCHANTMENT, it.map()?.get("enchantments")) }
            "minecraft:attribute_modifiers" -> collection(value.map()?.get("modifiers")) { holders(ATTRIBUTE, it.map()?.get("attribute")) }
            "minecraft:trim" -> value.map()?.let {
                holders(TRIM_MATERIAL, it["material"])
                holders(TRIM_PATTERN, it["pattern"])
            }
            "minecraft:jukebox_playable" -> holders(JUKEBOX_SONG, value.map()?.get("song"))
            "minecraft:villager/variant" -> holders(VILLAGER_TYPE, value)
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
        private val ATTRIBUTE = minecraft("attribute")
        private val TRIM_MATERIAL = minecraft("trim_material")
        private val TRIM_PATTERN = minecraft("trim_pattern")
        private val JUKEBOX_SONG = minecraft("jukebox_song")
        private val VILLAGER_TYPE = minecraft("villager_type")
        private val BLOCK_ENTITY_TYPE = minecraft("block_entity_type")
        private val DAMAGE_TYPE = minecraft("damage_type")
        private val INSTRUMENT = minecraft("instrument")
        private val BANNER_PATTERN = minecraft("banner_pattern")
        private val MAP_DECORATION_TYPE = minecraft("map_decoration_type")
        private val BLOCK_TRANSFORMER = minecraft("block_transformer")
        private val DISPENSE_BEHAVIOR = minecraft("dispense_behavior")
        private val DIALOG = minecraft("dialog")
        private val VARIANTS = mapOf(
            minecraft("villager/variant") to VILLAGER_TYPE,
            minecraft("painting/variant") to minecraft("painting_variant"),
            minecraft("provides_pottery_pattern") to minecraft("decorated_pot_pattern"),
            minecraft("frog/variant") to minecraft("frog_variant"),
            minecraft("zombie_nautilus/variant") to minecraft("zombie_nautilus_variant"),
        ) + listOf("wolf", "pig", "cow", "chicken", "cat").flatMap { listOf(minecraft("$it/variant") to minecraft("${it}_variant"), minecraft("$it/sound_variant") to minecraft("${it}_sound_variant")) }
        private val APPLY_EFFECTS = minecraft("apply_effects")
        private val REMOVE_EFFECTS = minecraft("remove_effects")

        private inline fun check(registries: CommandRegistryView, test: ComponentReferences.() -> Unit): String? = try {
            ComponentReferences(registries).test()
            null
        } catch (error: Invalid) {
            error.message
        }

        /** The error text of the references of component [id], null when they all resolve. */
        fun component(registries: CommandRegistryView, id: ResourceLocation, value: Any) = check(registries) { component(id, value) }

        fun predicate(registries: CommandRegistryView, id: ResourceLocation, value: Any) = check(registries) { predicate(id, value) }

        fun text(registries: CommandRegistryView, value: Any) = check(registries) { text(value) }

        fun style(registries: CommandRegistryView, value: Map<*, *>) = check(registries) { style(value) }
    }
}
