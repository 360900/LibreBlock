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

/** The steps for entity data. */
internal object EntityDataFixer {
    private const val DROP_CHANCE = 0.085f
    private val ARMOR = listOf("feet", "legs", "chest", "head")
    private val HANDS = listOf("mainhand", "offhand")
    private val WOODS = setOf("spruce", "birch", "jungle", "acacia", "cherry", "dark_oak", "mangrove")
    private val HORSES = setOf("horse", "skeleton_horse", "zombie_horse", "donkey", "mule", "camel", "llama", "trader_llama")
    private val OPERATIONS = listOf("add_value", "add_multiplied_base", "add_multiplied_total")
    private val WEATHER = listOf("unaffected", "exposed", "weathered", "oxidized")

    /** The old and new base follow range of the mobs whose default changed. */
    private val FOLLOW_RANGES = mapOf(
        "villager" to (48.0 to 16.0), "bee" to (48.0 to 16.0), "allay" to (48.0 to 16.0), "llama" to (40.0 to 16.0),
        "piglin_brute" to (16.0 to 12.0), "warden" to (16.0 to 24.0),
    )

    /** Renamed entity types; the old id alone does not say which boat or thrown potion is meant. */
    private val TYPES = mapOf(
        "minecraft:boat" to "minecraft:oak_boat", "minecraft:chest_boat" to "minecraft:oak_chest_boat",
        "minecraft:potion" to "minecraft:splash_potion", "minecraft:zombie_pigman" to "minecraft:zombified_piglin",
    )

    /** Today's id of an entity type that an older release names [id]. */
    fun type(id: String) = TYPES[id] ?: id

    fun fix(step: Int, data: MutableNbt) {
        val id = identifier(data["id"])?.removePrefix("minecraft:") ?: return
        BlockDataFixer.state(step, state(step, id, data))
        when (step) {
            3828 -> data["Offers"].compound?.get("Recipes").list?.forEach { raw ->
                val trade = raw.compound ?: return@forEach
                val item = trade["buyB"].compound
                val name = identifier(item?.get("id"))
                if (item == null || name == null || name == "minecraft:air" || item.int("count") == 0) trade -= "buyB"
            }

            3945 -> attributes(data)
            4055, 4888 -> for (raw in data["attributes"].list.orEmpty()) raw.compound?.let { it["id"] = ComponentFixer.attribute(step, it["id"] ?: return@let) }
            4067 -> if (id == "boat" || id == "chest_boat") {
                val wood = data.remove("Type")
                data["id"] = "minecraft:" + if (wood == "bamboo") (if (id == "boat") "bamboo_raft" else "bamboo_chest_raft") else "${if (wood in WOODS) wood else "oak"}_$id"
            }

            4081 -> if (id == "salmon" && data["type"] != "large") data["type"] = "medium"
            4173 -> if (id == "tnt_minecart") data.rename("TNTFuse", "fuse")
            4187 -> FOLLOW_RANGES[id]?.let { (old, new) ->
                for (raw in data["attributes"].list.orEmpty()) raw.compound?.let { if (identifier(it["id"]) == "minecraft:follow_range" && it.double("base") == old) it["base"] = new }
            }

            4293 -> dropChances(data)
            4296 -> if (id == "area_effect_cloud") data["potion_duration_scale"] = 0.25f
            4300 -> {
                if (id in HORSES) data.rename("SaddleItem", "saddle")
                if ((id == "pig" || id == "strider") && truthy(data.remove("Saddle"))) data["saddle"] = linkedMapOf("id" to "minecraft:saddle", "count" to 1)
                if ((id in HORSES || id == "pig" || id == "strider") && "saddle" in data) data.child("drop_chances")["saddle"] = 2.0f
            }

            4301 -> equipment(data)
            4303 -> (data.remove("FallDistance") as? Number)?.let { data["fall_distance"] = it.toDouble() }
            4306 -> if (id == "potion") data["id"] = if (identifier(data["Item"].compound?.get("id")) == "minecraft:lingering_potion") "minecraft:lingering_potion" else "minecraft:splash_potion"
            4314 -> positions(id, data)
            4424 -> data["locator_bar_icon"].compound?.let { it["style"] = "minecraft:default" }
            4535 -> if (id == "copper_golem") data["weather_state"]?.let { data["weather_state"] = WEATHER.getOrNull((it as? Number)?.toInt() ?: 0) ?: WEATHER[0] }
            4763 -> if (id == "villager" || id == "zombie_villager") data["VillagerDataFinalized"] = true
            4885 -> if (id == "falling_block" && identifier(data["TileEntityData"].compound?.get("id")) == "minecraft:bed") data -= "TileEntityData"
        }
    }

    /** The block state an entity of type [id] stores. */
    private fun state(step: Int, id: String, data: MutableNbt): Any? = when (id) {
        "falling_block" -> data["BlockState"]
        "block_display", "tnt" -> data["block_state"]
        "enderman" -> data["carriedBlockState"]
        "arrow", "spectral_arrow", "trident" -> data["inBlockState"]
        "area_effect_cloud" -> data[if (step < 4420) "Particle" else "custom_particle"].compound?.get("block_state")
        else -> if (id.endsWith("minecart")) data["DisplayState"] else null
    }

    private fun attributes(data: MutableNbt) {
        data.rename("Attributes", "attributes")
        for (raw in data["attributes"].list.orEmpty()) {
            val attribute = raw.compound ?: continue
            attribute.renameAll("Name" to "id", "Base" to "base", "Modifiers" to "modifiers")
            val modifiers = attribute["modifiers"].list ?: continue
            for (entry in modifiers) entry.compound?.let { modifier ->
                modifier.renameAll("UUID" to "uuid", "Name" to "name", "Amount" to "amount", "Operation" to "operation")
                modifier["operation"] = OPERATIONS.getOrNull((modifier["operation"] as? Number)?.toInt() ?: return@let) ?: "invalid"
            }
            attribute["modifiers"] = ModifierFixer.fix(modifiers)
        }
    }

    private fun dropChances(data: MutableNbt) {
        val chances = LinkedHashMap<String, Any>()
        fun add(slot: String, value: Any?) {
            val chance = (value as? Number)?.toFloat() ?: return
            if (chance != DROP_CHANCE) chances[slot] = chance
        }
        data.remove("ArmorDropChances").list?.let { for ((index, slot) in ARMOR.withIndex()) add(slot, it.getOrNull(index)) }
        data.remove("HandDropChances").list?.let { for ((index, slot) in HANDS.withIndex()) add(slot, it.getOrNull(index)) }
        add("body", data.remove("body_armor_drop_chance"))
        if (chances.isNotEmpty()) data["drop_chances"] = chances
    }

    private fun equipment(data: MutableNbt) {
        val equipment = LinkedHashMap<String, Any>()
        fun add(key: String, slots: List<String>) {
            val stacks = data.remove(key).list ?: return
            for ((index, slot) in slots.withIndex()) stacks.getOrNull(index).compound?.let { if ("id" in it) equipment[slot] = it }
        }
        add("ArmorItems", ARMOR)
        add("HandItems", HANDS)
        data.remove("body_armor_item")?.let { equipment["body"] = it }
        data.remove("saddle")?.let { equipment["saddle"] = it }
        if (equipment.isNotEmpty()) data["equipment"] = equipment
    }

    private fun position(data: MutableNbt, prefix: String, name: String) {
        val axes = listOf("X", "Y", "Z").map { data.remove(prefix + it) as? Number }
        if (null !in axes) data[name] = IntArray(axes.size) { axes[it]!!.toInt() }
    }

    private fun positions(id: String, data: MutableNbt) {
        position(data, "Sleeping", "sleeping_pos")
        when (id) {
            "vex" -> {
                position(data, "Bound", "bound_pos")
                data.rename("LifeTicks", "life_ticks")
            }

            "phantom" -> {
                position(data, "A", "anchor_pos")
                data.rename("Size", "size")
            }

            "turtle" -> {
                position(data, "HomePos", "home_pos")
                data.rename("HasEgg", "has_egg")
                for (axis in listOf("X", "Y", "Z")) data -= "TravelPos$axis"
            }

            "item_frame", "glow_item_frame", "painting", "leash_knot" -> position(data, "Tile", "block_pos")
        }
    }
}
