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

package org.libreblock.data.entities.block

import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.predicates.BlockEntitySave
import java.util.Locale

/** Spawn data shared by mob spawners and trial spawners (spec `block/adventure-predicates`, Client save used by NBT). */
data class SpawnDataModel(
    val entity: Map<String, Any>,
    val entityId: String?,
    val customRules: CustomSpawnRules?,
    val equipment: Equipment?,
) {
    data class CustomSpawnRules(
        val blockMin: Int = 0,
        val blockMax: Int = 15,
        val skyMin: Int = 0,
        val skyMax: Int = 15,
    ) {
        val default get() = blockMin == 0 && blockMax == 15 && skyMin == 0 && skyMax == 15
    }

    data class Equipment(
        val lootTable: String,
        val chances: Map<String, Float>?,
    )

    fun toNbt(): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        out["entity"] = BlockEntitySave.normalizeNbt(entity) ?: emptyMap<String, Any>()
        customRules?.let { rules ->
            val map = LinkedHashMap<String, Any>()
            if (rules.blockMin != 0 || rules.blockMax != 15) map["block_light_limit"] = interval(rules.blockMin, rules.blockMax)
            if (rules.skyMin != 0 || rules.skyMax != 15) map["sky_light_limit"] = interval(rules.skyMin, rules.skyMax)
            out["custom_spawn_rules"] = map
        }
        equipment?.let { equipment ->
            val map = LinkedHashMap<String, Any>()
            map["loot_table"] = equipment.lootTable
            val chances = equipment.chances
            if (!chances.isNullOrEmpty()) {
                val values = SLOTS.mapNotNull { slot -> chances[slot]?.let { slot to it } }.toMap()
                if (values.size == SLOTS.size && values.values.all { BlockEntitySave.floatEquals(it, values.values.first()) }) {
                    map["slot_drop_chances"] = values.values.first()
                } else if (values.isNotEmpty()) {
                    val compound = LinkedHashMap<String, Any>()
                    for (slot in SLOTS) values[slot]?.let { compound[slot] = it }
                    map["slot_drop_chances"] = compound
                }
            }
            out["equipment"] = map
        }
        return out
    }

    companion object {
        val SLOTS = listOf("mainhand", "offhand", "feet", "legs", "chest", "head", "body", "saddle")

        fun parse(data: Map<*, *>?): SpawnDataModel {
            if (data == null) return SpawnDataModel(emptyMap(), null, null, null)
            val entityMap = data["entity"] as? Map<*, *>
            val entity = LinkedHashMap<String, Any>()
            var entityId: String? = null
            if (entityMap != null) {
                for ((key, value) in entityMap) {
                    val name = key?.toString() ?: continue
                    if (name == "id") continue
                    val normalized = BlockEntitySave.normalizeNbt(value) ?: continue
                    entity[name] = normalized
                }
                val rawId = entityMap["id"] as? String
                val normalized = AdventurePredicates.normalizeIdentifier(rawId)
                if (normalized != null) {
                    entityId = normalized
                    entity["id"] = normalized
                }
            } else {
                val rawId = data["id"] as? String
                val normalized = AdventurePredicates.normalizeIdentifier(rawId)
                if (normalized != null) {
                    entityId = normalized
                    entity["id"] = normalized
                }
            }
            return SpawnDataModel(entity, entityId, parseCustomRules(data["custom_spawn_rules"]), parseEquipment(data["equipment"]))
        }

        private fun parseCustomRules(value: Any?): CustomSpawnRules? {
            val map = value as? Map<*, *> ?: return null
            var invalid = false
            fun parseLimit(raw: Any?): IntRange? {
                if (raw == null) return null
                val range = when (raw) {
                    is Number -> raw.toInt().let { intArrayOf(it, it) }
                    is IntArray -> if (raw.size == 2) intArrayOf(raw[0], raw[1]) else return null
                    is List<*> -> if (raw.size == 2 && raw.all { it is Number }) intArrayOf((raw[0] as Number).toInt(), (raw[1] as Number).toInt()) else return null
                    is Map<*, *> -> {
                        val min = (raw["min_inclusive"] as? Number)?.toInt() ?: return null
                        val max = (raw["max_inclusive"] as? Number)?.toInt() ?: return null
                        intArrayOf(min, max)
                    }

                    else -> return null
                }
                if (range[0] > range[1]) return null
                if (range[0] !in 0..15 || range[1] !in 0..15) invalid = true
                return range[0]..range[1]
            }
            val block = parseLimit(map["block_light_limit"])
            val sky = parseLimit(map["sky_light_limit"])
            if (invalid) return null
            val blockMin = block?.first ?: 0
            val blockMax = block?.last ?: 15
            val skyMin = sky?.first ?: 0
            val skyMax = sky?.last ?: 15
            return CustomSpawnRules(blockMin, blockMax, skyMin, skyMax)
        }

        private fun parseEquipment(value: Any?): Equipment? {
            val map = value as? Map<*, *> ?: return null
            val loot = AdventurePredicates.normalizeIdentifier(map["loot_table"] as? String) ?: return null
            val raw = map["slot_drop_chances"] ?: return Equipment(loot, null)
            val chances = when (raw) {
                is Number -> SLOTS.associateWith { raw.toFloat() }
                is Map<*, *> -> {
                    val out = LinkedHashMap<String, Float>()
                    for (slot in SLOTS) {
                        val chance = raw[slot] as? Number ?: continue
                        out[slot] = chance.toFloat()
                    }
                    out
                }

                else -> emptyMap()
            }
            return Equipment(loot, chances.takeIf { it.isNotEmpty() })
        }

        private fun interval(min: Int, max: Int): Any = if (min == max) min else listOf(min, max)
    }
}
