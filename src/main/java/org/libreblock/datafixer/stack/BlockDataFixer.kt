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

/** The steps for block entity data and for the block states stored in block entities and entities. */
internal object BlockDataFixer {
    private const val MAX_NAME = 16
    private val SPAWNER_KEYS = listOf(
        "spawn_range", "total_mobs", "simultaneous_mobs", "total_mobs_added_per_player", "simultaneous_mobs_added_per_player",
        "ticks_between_spawn", "spawn_potentials", "loot_tables_to_eject", "items_to_drop_when_ominous",
    )

    fun fix(step: Int, data: MutableNbt) {
        val id = identifier(data["id"])?.removePrefix("minecraft:")
        if (id == "piston") state(step, data["blockState"])
        when (step) {
            3820 -> if (id == "skull") {
                val extra = data.remove("ExtraType")
                (data.remove("SkullOwner") ?: extra)?.let { data["profile"] = profile(it) }
            }

            3825 -> when (id) {
                "banner" -> if (TextFixer.translate(data["CustomName"]) == ComponentFixer.OMINOUS_BANNER) {
                    data["components"] = linkedMapOf("minecraft:item_name" to data.remove("CustomName")!!, "minecraft:hide_additional_tooltip" to LinkedHashMap<String, Any>())
                }

                "trial_spawner" -> for (key in SPAWNER_KEYS) data.remove(key)?.let { data.child("normal_config")[key] = it }
            }

            3833 -> if (id == "brushable_block") {
                val item = data["item"].compound ?: return
                if (identifier(item["id"]) == "minecraft:air" || "count" in item && item.int("count") == 0) data -= "item"
            }

            3945 -> if (id == "jukebox") {
                val ticks = (data["TickCount"] as? Number ?: 0).toLong() - (data["RecordStartTick"] as? Number ?: 0).toLong()
                for (key in listOf("IsPlaying", "TickCount", "RecordStartTick")) data -= key
                if (ticks > 0) data["ticks_since_song_started"] = ticks
            }

            4054 -> if (id == "banner") data["components"].compound?.let(ComponentFixer::ominous)
            4061 -> if (id == "trial_spawner") TrialSpawnerFixer.fix(data)
            4068 -> {
                data.rename("Lock", "lock")
                ComponentFixer.lock(step, data, "lock")
            }

            4176 -> ComponentFixer.lock(step, data, "lock")
            4181 -> if (id == "furnace" || id == "smoker" || id == "blast_furnace") {
                data.renameAll("CookTime" to "cooking_time_spent", "CookTimeTotal" to "cooking_total_time", "BurnTime" to "lit_time_remaining")
                data["lit_time_remaining"]?.let { data["lit_total_time"] = it }
            }

            4541 -> if (id == "jigsaw") (data["final_state"] as? String)?.let { data["final_state"] = chain(it) }
            4996 -> if (id == "decorated_pot") ComponentFixer.pot(data["sherds"].list.orEmpty())?.let { data["sherds"] = it }
            5002 -> if (id == "sign" || id == "hanging_sign") data["allow_op_features"] = true
        }
    }

    private fun chain(state: String): String {
        val end = state.indexOfFirst { it == '[' || it == '{' }.let { if (it < 0) state.length else it }
        return if (identifier(state.substring(0, end)) == ComponentFixer.CHAIN) ComponentFixer.IRON_CHAIN + state.substring(end) else state
    }

    private fun named(name: Any?): MutableNbt = LinkedHashMap<String, Any>().also {
        if (name is String && name.length <= MAX_NAME && name.all { char -> char in '!'..'~' }) it["name"] = name
    }

    private fun profile(owner: Any): MutableNbt {
        val old = owner.compound ?: return named(owner)
        val profile = named(old["Name"])
        old["Id"]?.let { profile["id"] = it }
        old["Properties"].compound?.let { properties ->
            profile["properties"] = properties.flatMapTo(ArrayList<Any>()) { (name, values) ->
                values.list.orEmpty().mapNotNull { it.compound }.map { value ->
                    linkedMapOf<String, Any>("name" to name).apply {
                        value["Value"]?.let { this["value"] = it }
                        value["Signature"]?.let { this["signature"] = it }
                    }
                }
            }
        }
        return profile
    }

    fun state(step: Int, value: Any?) {
        val state = value.compound ?: return
        val name = identifier(state["Name"])
        val properties = state["Properties"].compound
        when (step) {
            4294 -> if (name == "minecraft:creaking_heart") properties?.remove("active")?.let { properties["creaking_heart_state"] = if (it == "true") "awake" else "uprooted" }
            4305 -> if (name == "minecraft:test_block") properties?.rename("test_block_mode", "mode")
            4541 -> if (name == ComponentFixer.CHAIN) state["Name"] = ComponentFixer.IRON_CHAIN
            5006 -> state.renameAll("Name" to "id", "Properties" to "properties")
        }
    }
}
