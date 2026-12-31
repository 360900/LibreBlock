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

package org.libreblock.datafixer.stack

/** The steps that change a stack itself: its id and its components. */
internal object ComponentFixer {
    private val MAP_NAMES = listOf(
        "buried_treasure", "explorer_jungle", "explorer_swamp", "mansion", "monument", "trial_chambers",
        "village_desert", "village_plains", "village_savanna", "village_snowy", "village_taiga",
    ).map { "filled_map.$it" }.toSet()
    const val OMINOUS_BANNER = "block.minecraft.ominous_banner"
    const val OMINOUS_NAME = """{"translate":"block.minecraft.ominous_banner"}"""

    private val IDS = mapOf(
        "minecraft:ocean_explorer_map" to "minecraft:ocean_monument_map",
        "minecraft:swamp_explorer_map" to "minecraft:swamp_hut_map",
        "minecraft:trial_explorer_map" to "minecraft:buried_trial_chambers_map",
        "minecraft:woodland_explorer_map" to "minecraft:woodland_mansion_map",
        "minecraft:jungle_explorer_map" to "minecraft:jungle_pyramid_map",
    )

    private class Explorer(val item: String, val name: String)

    private val EXPLORERS = mapOf(
        "mansion" to Explorer("woodland_explorer_map", "mansion"),
        "monument" to Explorer("ocean_explorer_map", "monument"),
        "trial_chambers" to Explorer("trial_explorer_map", "trial_chambers"),
        "jungle_temple" to Explorer("jungle_explorer_map", "explorer_jungle"),
        "swamp_hut" to Explorer("swamp_explorer_map", "explorer_swamp"),
        "red_x" to Explorer("buried_treasure_map", "buried_treasure"),
    ) + listOf("desert", "plains", "savanna", "snowy", "taiga").associate { "village_$it" to Explorer("${it}_village_map", "village_$it") }

    private val AXOLOTLS = listOf("lucy", "wild", "gold", "cyan", "blue")
    private val FISH = mapOf(
        0 to "kob", 1 to "flopper", 256 to "sunstreak", 257 to "stripey", 512 to "snooper", 513 to "glitter",
        768 to "dasher", 769 to "blockfish", 1024 to "brinely", 1025 to "betty", 1280 to "spotty", 1281 to "clayfish",
    )
    private val COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")

    private val SHOWN = listOf("trim", "unbreakable", "dyed_color", "attribute_modifiers", "enchantments", "stored_enchantments", "jukebox_playable", "can_place_on", "can_break")
    private val WRAPPED = mapOf(
        "dyed_color" to "rgb", "attribute_modifiers" to "modifiers", "enchantments" to "levels", "stored_enchantments" to "levels",
        "jukebox_playable" to "song", "can_place_on" to "predicates", "can_break" to "predicates",
    )
    private val ADDITIONAL = listOf(
        "banner_patterns", "bees", "block_entity_data", "block_state", "bundle_contents", "charged_projectiles", "container", "container_loot", "firework_explosion",
        "fireworks", "instrument", "map_id", "painting/variant", "pot_decorations", "potion_contents", "tropical_fish/pattern", "written_book_content",
    )

    /** Today's id of an item that an older release names [id]. */
    fun item(id: String) = if (id == CHAIN) IRON_CHAIN else IDS[id] ?: id

    fun fix(step: Int, stack: MutableNbt) {
        when (step) {
            4541 -> if (identifier(stack["id"]) == CHAIN) stack["id"] = IRON_CHAIN
            5012 -> IDS[identifier(stack["id"])]?.let { stack["id"] = it }
        }
        fix(step, stack, stack["components"].compound ?: return)
    }

    private fun fix(step: Int, stack: MutableNbt, components: MutableNbt) {
        val item = identifier(stack["id"])
        when (step) {
            3820 -> {
                components.renameComponent("minecraft:lodestone_target", "minecraft:lodestone_tracker")
                components["minecraft:lodestone_tracker"].compound?.let { tracker ->
                    val position = tracker.remove("pos")
                    val dimension = tracker.remove("dimension")
                    if (position != null && dimension != null) tracker["target"] = linkedMapOf("pos" to position, "dimension" to dimension)
                }
            }

            3825 -> {
                val key = TextFixer.translate(components["minecraft:custom_name"])
                if (item == "minecraft:white_banner" && key == OMINOUS_BANNER || item == "minecraft:filled_map" && key in MAP_NAMES) components.rename("minecraft:custom_name", "minecraft:item_name")
            }

            3945 -> components["minecraft:attribute_modifiers"].compound?.let { it["modifiers"] = ModifierFixer.fix(it["modifiers"].list ?: return@let) }
            4054 -> if (item == "minecraft:white_banner") ominous(components)
            4055, 4888 -> {
                val modifiers = components["minecraft:attribute_modifiers"] // a plain list since 4307
                for (modifier in (modifiers.list ?: modifiers.compound?.get("modifiers").list).orEmpty()) modifier.compound?.let { it["type"] = attribute(step, it["type"] ?: return@let) }
            }
            4059 -> food(components)
            4064 -> {
                if (components.remove("minecraft:fire_resistant") != null) components["minecraft:damage_resistant"] = linkedMapOf("types" to "#minecraft:is_fire")
                components.rename("!minecraft:fire_resistant", "!minecraft:damage_resistant")
            }

            4068, 4176 -> lock(step, components, "minecraft:lock")
            4175 -> {
                components["minecraft:equippable"].compound?.rename("model", "asset_id")
                components["minecraft:custom_model_data"]?.let { components["minecraft:custom_model_data"] = linkedMapOf("floats" to mutableListOf<Any>((it as? Number)?.toFloat() ?: 0.0f)) }
            }

            4299 -> variants(item, components)
            4307 -> tooltip(components)
            4541 -> for (key in listOf("minecraft:can_break", "minecraft:can_place_on")) {
                val predicates = components[key] ?: continue
                for (predicate in predicates.list ?: listOf(predicates)) chains(predicate.compound ?: continue)
            }

            4649 -> components["minecraft:consumable"].compound?.let { if (it["animation"] == "spear") it["animation"] = "trident" }
            4885 -> if (identifier(components["minecraft:block_entity_data"].compound?.get("id")) == "minecraft:bed") components -= "minecraft:block_entity_data"
            4996 -> components["minecraft:pot_decorations"].list?.let { components["minecraft:pot_decorations"] = pot(it) ?: return }
            5007 -> attack(components)
            5008 -> explorer(stack, item, components)
            5014 -> components -= "minecraft:block_transformer"
            5016 -> if (item == "minecraft:map" && components["minecraft:item_name"] == mapOf("translate" to "filled_map.buried_treasure")) {
                components["minecraft:item_name"] = linkedMapOf("translate" to "item.minecraft.buried_treasure_map")
            }

            5125 -> {
                components["minecraft:equippable"].compound?.let {
                    it.putIfAbsent("equip_sound", "minecraft:item.armor.equip_generic")
                    it.putIfAbsent("shearing_sound", "minecraft:item.shears.snip")
                }
                components["minecraft:consumable"].compound?.putIfAbsent("sound", "minecraft:entity.generic.eat")
            }
        }
    }

    private fun MutableNbt.renameComponent(from: String, to: String) = renameAll(from to to, "!$from" to "!$to")

    /** The attribute id after the prefix removal of 4055 or the rename of 4888. */
    fun attribute(step: Int, id: Any): Any {
        val name = identifier(id) ?: return id
        if (step == 4888) return if (name == "minecraft:nameplate_distance") "minecraft:name_tag_distance" else id
        val prefix = ATTRIBUTE_PREFIXES.find { name.startsWith(it) } ?: return id
        return "minecraft:" + name.removePrefix(prefix)
    }

    private val ATTRIBUTE_PREFIXES = listOf("generic.", "horse.", "player.", "zombie.").map { "minecraft:$it" }

    fun ominous(components: MutableNbt) {
        if (TextFixer.translate(components["minecraft:item_name"]) != OMINOUS_BANNER) return
        components["minecraft:item_name"] = OMINOUS_NAME
        components["minecraft:rarity"] = "uncommon"
    }

    private fun food(components: MutableNbt) {
        val food = components["minecraft:food"].compound ?: return
        val seconds = (food.remove("eat_seconds") as? Number)?.toFloat() ?: 1.6f
        val effects = food.remove("effects").list.orEmpty().mapNotNullTo(ArrayList<Any>()) { raw ->
            val effect = raw.compound ?: return@mapNotNullTo null
            linkedMapOf<String, Any>(
                "type" to "minecraft:apply_effects",
                "effects" to listOfNotNull(effect["effect"]).toMutableList(),
                "probability" to ((effect["probability"] as? Number)?.toFloat() ?: 1.0f),
            )
        }
        food.remove("using_converts_to")?.let { components["minecraft:use_remainder"] = it }
        components["minecraft:consumable"] = linkedMapOf("consume_seconds" to seconds, "on_consume_effects" to effects)
    }

    /** The lock [key]: a key name becomes a predicate on the custom name, one for an empty name goes. */
    fun lock(step: Int, owner: MutableNbt, key: String) {
        val lock = owner[key] ?: return
        if (step == 4176) {
            if (lock == named("")) owner -= key
            return
        }
        if (lock is String && lock.isNotEmpty()) owner[key] = named(lock) else owner -= key
    }

    private fun named(name: String): MutableNbt {
        val quoted = "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return linkedMapOf("components" to linkedMapOf<String, Any>("minecraft:custom_name" to quoted))
    }

    private fun variants(item: String?, components: MutableNbt) {
        val bucket = components["minecraft:bucket_entity_data"].compound
        when (item) {
            "minecraft:salmon_bucket" -> bucket?.remove("type")?.let { components["minecraft:salmon/size"] = it }
            "minecraft:axolotl_bucket" -> bucket?.remove("Variant")?.let { components["minecraft:axolotl/variant"] = AXOLOTLS.getOrNull((it as? Number)?.toInt() ?: 0) ?: "lucy" }
            "minecraft:tropical_fish_bucket" -> bucket?.remove("BucketVariantTag")?.let {
                val variant = (it as? Number)?.toInt() ?: 0
                components["minecraft:tropical_fish/pattern"] = FISH[variant and 0xFFFF] ?: "kob"
                components["minecraft:tropical_fish/base_color"] = COLORS.getOrNull((variant shr 16) and 0xFF) ?: "white"
                components["minecraft:tropical_fish/pattern_color"] = COLORS.getOrNull((variant shr 24) and 0xFF) ?: "white"
            }

            "minecraft:painting" -> {
                val entity = components["minecraft:entity_data"].compound?.takeIf { it["id"] == "minecraft:painting" } ?: return
                entity.remove("variant")?.let { components["minecraft:painting/variant"] = it }
                if (entity.size == 1) components -= "minecraft:entity_data"
            }
        }
    }

    private fun tooltip(components: MutableNbt) {
        val hidden = LinkedHashSet<String>()
        for (name in SHOWN) {
            val key = "minecraft:$name"
            val component = components[key].compound ?: continue
            if (name.startsWith("can_") && "predicates" !in component) continue
            if (component.remove("show_in_tooltip")?.let { !truthy(it) } == true) hidden += key
            component[WRAPPED[name] ?: continue]?.let { components[key] = it }
        }
        if (components.remove("minecraft:hide_additional_tooltip") != null) for (name in ADDITIONAL) if ("minecraft:$name" in components) hidden += "minecraft:$name"
        val hide = components.remove("minecraft:hide_tooltip") != null
        if (hide || hidden.isNotEmpty()) components["minecraft:tooltip_display"] = linkedMapOf("hide_tooltip" to hide, "hidden_components" to hidden.toMutableList())
    }

    private fun chains(predicate: MutableNbt) {
        predicate["blocks"].list?.replaceAll { if (identifier(it) == CHAIN) IRON_CHAIN else it }
        if (identifier(predicate["blocks"]) == CHAIN) predicate["blocks"] = IRON_CHAIN
    }

    /** The four sides of a pot from its old list; null when a side has an empty id, which leaves the list as it is. */
    fun pot(sherds: List<Any>): MutableNbt? {
        val sides = List(SIDES.size) { sherds.getOrNull(it) as? String ?: "minecraft:brick" }
        if (sides.any { it.isEmpty() }) return null
        return SIDES.withIndex().associateTo(LinkedHashMap()) { (index, side) -> side to linkedMapOf("id" to sides[index]) }
    }

    private val SIDES = listOf("back", "left", "right", "front")

    private fun attack(components: MutableNbt) {
        for (marker in listOf("", "!")) components.remove("${marker}minecraft:swing_animation")?.let {
            components["${marker}minecraft:attack_animation"] = it
            components["${marker}minecraft:interact_animation"] = mutable(it)!!
        }
        hidden(components) { if (it == "minecraft:swing_animation") listOf("minecraft:attack_animation", "minecraft:interact_animation") else listOf(it) }
    }

    private fun hidden(components: MutableNbt, replace: (Any) -> List<Any>) {
        val display = components["minecraft:tooltip_display"].compound ?: return
        display["hidden_components"] = display["hidden_components"].list?.flatMapTo(ArrayList()) { replace(identifier(it) ?: it) } ?: return
    }

    private fun explorer(stack: MutableNbt, item: String?, components: MutableNbt) {
        if (item == "minecraft:filled_map") {
            val type = identifier(components["minecraft:map_decorations"].compound?.get("+").compound?.get("type"))
            EXPLORERS[type?.removePrefix("minecraft:")]?.let {
                stack["id"] = "minecraft:${it.item}"
                if (components["minecraft:item_name"] == mapOf("translate" to "filled_map.${it.name}")) components -= "minecraft:item_name"
            }
        }
        components -= "minecraft:map_color"
        components -= "!minecraft:map_color"
        hidden(components) { if (it == "minecraft:map_color") emptyList() else listOf(it) }
    }

    const val CHAIN = "minecraft:chain"
    const val IRON_CHAIN = "minecraft:iron_chain"
}
