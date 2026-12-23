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

import java.util.UUID

/** Gives attribute modifiers the id that replaced their uuid and name. */
object ModifierFixer {
    private val UUIDS = mapOf(
        "736565d2-e1a7-403d-a3f8-1aeb3e302542" to "creative_mode_block_range",
        "98491ef6-97b1-4584-ae82-71a8cc85cf73" to "creative_mode_entity_range",
        "91aeaa56-376b-4498-935b-2f7f68070635" to "effect.speed",
        "7107de5e-7ce8-4030-940e-514c1f160890" to "effect.slowness",
        "af8b6e3f-3328-4c0a-aa36-5ba2bb9dbef3" to "effect.haste",
        "55fced67-e92a-486e-9800-b47f202c4386" to "effect.mining_fatigue",
        "648d7064-6a60-4f59-8abe-c2c23a6dd7a9" to "effect.strength",
        "c0105bf3-aef8-46b0-9ebc-92943757ccbe" to "effect.jump_boost",
        "22653b89-116e-49dc-9b6b-9971489b5be5" to "effect.weakness",
        "5d6f0ba2-1186-46ac-b896-c61c5cee99cc" to "effect.health_boost",
        "eae29cf0-701e-4ed6-883a-96f798f3dab5" to "effect.absorption",
        "03c3c89d-7037-4b42-869f-b146bcb64d2e" to "effect.luck",
        "cc5af142-2bd2-4215-b636-2605aed11727" to "effect.unluck",
        "6555be74-63b3-41f1-a245-77833b3c2562" to "evil",
        "1eaf83ff-7207-4596-b37a-d7a07b3ec4ce" to "powder_snow",
        "662a6b8d-da3e-4c1c-8813-96ea6097278d" to "sprinting",
        "020e0dfb-87ae-4653-9556-831010e291a0" to "attacking",
        "49455a49-7ec5-45ba-b886-3b90b23a1718" to "attacking",
        "766bfa64-11f3-11ea-8d71-362b9e155667" to "baby",
        "b9766b59-9566-4402-bc1f-2ee2a276d836" to "baby",
        "7e0292f2-9434-48d5-a29f-9583af7df27f" to "covered",
        "9e362924-01de-4ddd-a2b2-d0f7a405a174" to "suffocating",
        "5cd17e52-a79a-43d3-a529-90fde04b181e" to "drinking",
        "845db27c-c624-495f-8c9f-6020a9a58b6b" to "armor.boots",
        "d8499b04-0e66-4726-ab29-64469d734e0d" to "armor.leggings",
        "9f3d476d-c118-4544-8365-64846904b48e" to "armor.chestplate",
        "2ad3f246-fee1-4e67-b886-69fd380bb150" to "armor.helmet",
        "c1c72771-8b8e-ba4a-ace0-81a93c8928b2" to "armor.body",
        "b572ecd2-ac0c-4071-abde-9594af072a37" to "enchantment.fire_protection",
        "40a9968f-5c66-4e2f-b7f4-2ec2f4b3e450" to "enchantment.blast_protection",
        "07a65791-f64d-4e79-86c7-f83932f007ec" to "enchantment.respiration",
        "60b1b7db-fffd-4ad0-817c-d6c6a93d8a45" to "enchantment.aqua_affinity",
        "11dc269a-4476-46c0-aff3-9e17d7eb6801" to "enchantment.depth_strider",
        "87f46a96-686f-4796-b035-22e16ee9e038" to "enchantment.soul_speed",
        "b9716dbd-50df-4080-850e-70347d24e687" to "enchantment.soul_speed",
        "92437d00-c3a7-4f2e-8f6c-1f21585d5dd0" to "enchantment.swift_sneak",
        "5d3d087b-debe-4037-b53e-d84f3ff51f17" to "enchantment.sweeping_edge",
        "3ceb37c0-db62-46b5-bd02-785457b01d96" to "enchantment.efficiency",
        "cb3f55d3-645c-4f38-a497-9c13a33db5cf" to "base_attack_damage",
        "fa233e1c-4180-4865-b01b-bcce9785aca3" to "base_attack_speed",
    )
    private val NAMES = mapOf(
        "Random spawn bonus" to "random_spawn_bonus",
        "Random zombie-spawn bonus" to "zombie_random_spawn_bonus",
        "Leader zombie bonus" to "leader_zombie_bonus",
        "Zombie reinforcement callee charge" to "reinforcement_callee_charge",
        "Zombie reinforcement caller charge" to "reinforcement_caller_charge",
    )

    private fun uuid(value: Any?): String? {
        val ints = when (value) {
            is IntArray -> value.toList()
            is List<*> -> value.map { (it as? Number)?.toInt() ?: return null }
            else -> return null
        }
        if (ints.size != 4) return null
        fun long(high: Int, low: Int) = (high.toLong() shl 32) or (low.toLong() and 0xFFFFFFFFL)
        return UUID(long(ints[0], ints[1]), long(ints[2], ints[3])).toString()
    }

    /** In order of first appearance; an entry known by its name adds its amount to an earlier one with the same id, any other replaces it. */
    fun fix(modifiers: List<*>): MutableList<Any> {
        val fixed = LinkedHashMap<String, MutableNbt>()
        for (raw in modifiers) {
            val modifier = raw.compound ?: continue
            val uuid = uuid(modifier.remove("uuid"))
            val name = modifier.remove("name") as? String
            val known = UUIDS[uuid]
            val named = if (known == null) NAMES[name] else null
            val id = "minecraft:" + (known ?: named ?: uuid ?: "unknown")
            val earlier = fixed[id]
            if (named != null && earlier != null) {
                earlier["amount"] = earlier.double("amount") + modifier.double("amount")
                continue
            }
            modifier["id"] = id
            fixed[id] = modifier
        }
        return fixed.values.toMutableList()
    }
}
