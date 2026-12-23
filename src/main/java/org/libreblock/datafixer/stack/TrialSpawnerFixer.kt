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

/** Replaces the two configurations of a trial spawner by the names of the built-in pair they equal. */
internal object TrialSpawnerFixer {
    private val DEFAULTS = mapOf<String, Any>(
        "spawn_range" to 4, "total_mobs" to 6.0f, "simultaneous_mobs" to 2.0f,
        "total_mobs_added_per_player" to 2.0f, "simultaneous_mobs_added_per_player" to 1.0f, "ticks_between_spawn" to 40,
    )
    private val LOOT = listOf(
        mapOf("data" to "minecraft:spawners/ominous/trial_chamber/key", "weight" to 3),
        mapOf("data" to "minecraft:spawners/ominous/trial_chamber/consumables", "weight" to 7),
    )

    private class Mob(val entity: Map<String, Any>, val weight: Int = 1)
    private class Pair(val key: String, val normal: Map<String, Any>, val ominous: Map<String, Any>)

    private fun potentials(mobs: List<Mob>, equipment: String? = null) = mobs.map { mob ->
        val data = linkedMapOf<String, Any>("entity" to mob.entity)
        if (equipment != null) data["equipment"] = mapOf("loot_table" to "minecraft:equipment/trial_chamber_$equipment", "slot_drop_chances" to 0.0f)
        mapOf("data" to data, "weight" to mob.weight)
    }

    private fun config(simultaneous: Float, added: Float, ticks: Int, mobs: List<Mob>) =
        mapOf("simultaneous_mobs" to simultaneous, "simultaneous_mobs_added_per_player" to added, "ticks_between_spawn" to ticks, "spawn_potentials" to potentials(mobs))

    private fun ominous(vararg entries: kotlin.Pair<String, Any>) = mapOf<String, Any>("loot_tables_to_eject" to LOOT, *entries)
    private fun mob(name: String, vararg data: kotlin.Pair<String, Any>) = Mob(mapOf("id" to "minecraft:$name", *data))

    private fun equipped(key: String, mob: Mob, kind: String, simultaneous: Float = 3.0f, added: Float = 0.5f, ticks: Int = 20) =
        Pair(key, config(simultaneous, added, ticks, listOf(mob)), ominous("spawn_potentials" to potentials(listOf(mob), kind)))

    private fun swarm(key: String, vararg mobs: Mob) = Pair(key, config(3.0f, 0.5f, 20, mobs.toList()), ominous("simultaneous_mobs" to 4.0f, "total_mobs" to 12.0f))

    private val PAIRS = listOf(
        Pair("breeze", config(1.0f, 0.5f, 20, listOf(mob("breeze"))) + mapOf("total_mobs" to 2.0f, "total_mobs_added_per_player" to 1.0f), ominous("simultaneous_mobs" to 2.0f, "total_mobs" to 4.0f)),
        equipped("melee/husk", mob("husk"), "melee"),
        equipped("melee/zombie", mob("zombie"), "melee"),
        swarm("melee/spider", mob("spider")),
        equipped("ranged/poison_skeleton", mob("bogged"), "ranged"),
        equipped("ranged/skeleton", mob("skeleton"), "ranged"),
        equipped("ranged/stray", mob("stray"), "ranged"),
        equipped("slow_ranged/poison_skeleton", mob("bogged"), "ranged", 4.0f, 2.0f, 160),
        equipped("slow_ranged/skeleton", mob("skeleton"), "ranged", 4.0f, 2.0f, 160),
        equipped("slow_ranged/stray", mob("stray"), "ranged", 4.0f, 2.0f, 160),
        equipped("small_melee/baby_zombie", mob("zombie", "IsBaby" to 1.toByte()), "melee", 2.0f),
        swarm("small_melee/cave_spider", mob("cave_spider")),
        swarm("small_melee/silverfish", mob("silverfish")),
        swarm("small_melee/slime", Mob(mapOf("id" to "minecraft:slime", "Size" to 1), 3), Mob(mapOf("id" to "minecraft:slime", "Size" to 2), 1)),
    )

    private fun stripped(config: Map<String, Any>) = config.filter { (key, value) -> DEFAULTS[key] != value }

    fun fix(data: MutableNbt) {
        val normal = data["normal_config"].compound ?: return
        val ominous = data["ominous_config"].compound ?: return
        val pair = PAIRS.find { it.normal == normal && (it.ominous == ominous || stripped(it.normal + it.ominous) == stripped(ominous)) } ?: return
        data["normal_config"] = "minecraft:trial_chamber/${pair.key}/normal"
        data["ominous_config"] = "minecraft:trial_chamber/${pair.key}/ominous"
    }
}
