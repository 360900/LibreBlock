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

package org.libreblock.data.registries.registries

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.Rarities
import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.vanilla.VanillaData
import org.libreblock.data.vanilla.VanillaRelease
import org.libreblock.protocol.versions.Version
import org.libreblock.util.json.Jackson

/** Registries of a release in the entry format [Registries.load] reads: [BuiltinRegistries], [BlockStateTable], and the release's data generator for what no table replaces yet. */
object VanillaRegistries {
    private val ENTITIES = libreblock("entities/types.json")

    /** Game event packet ids, named by their effect on the client (id 1 ends rain, id 2 starts it). */
    private val GAME_EVENTS = listOf(
        "no_respawn_block", "rain_stop", "rain_start", "gamemode_change", "win_game", "demo_event", "arrow_hit_player",
        "rain_gradient_set", "thunder_gradient_set", "pufferfish_sting", "elder_guardian_effect", "immediate_respawn", "limited_crafting", "level_chunks_load_start",
    )

    /** Entity data serializer ids, from the public protocol documentation; variants and states are plain ids. */
    private val ENTITY_DATA_TYPES = listOf(
        "BYTE", "VAR_INT", "LONG", "FLOAT", "STRING", "TEXT_COMPONENT", "OPTIONAL_TEXT_COMPONENT", "ITEM_STACK", "BOOLEAN", "ROTATION",
        "VEC3I", "OPTIONAL_VEC3I", "DIRECTION", "OPTIONAL_UUID", "BLOCK_STATE", "OPTIONAL_BLOCK_STATE", "PARTICLE", "PARTICLES", "VILLAGER_DATA", "OPTIONAL_INTEGER",
        "POSE", "CAT_VARIANT", "CAT_SOUND_VARIANT", "COW_VARIANT", "COW_SOUND_VARIANT", "WOLF_VARIANT", "WOLF_SOUND_VARIANT", "FROG_VARIANT", "PIG_VARIANT", "PIG_SOUND_VARIANT",
        "CHICKEN_VARIANT", "CHICKEN_SOUND_VARIANT", "ZOMBIE_NAUTILUS_VARIANT", "OPTIONAL_GLOBAL_POSITION", "MOTIF", "SNIFFER_STATE", "ARMADILLO_STATE", "COPPER_GOLEM_STATE", "COPPER_OXIDATION_STATE", "VEC3F",
        "QUATERNIONF", "RESOLVABLE_PROFILE", "MAIN_ARM", "DYE_COLOR",
    )

    /** Statistic types by the registry their keys come from (spec ui/advancements-stats, `minecraft:stat_type`). */
    private val STAT_UNITS = mapOf(
        "minecraft:mined" to "BLOCK", "minecraft:crafted" to "ITEM", "minecraft:used" to "ITEM", "minecraft:broken" to "ITEM", "minecraft:picked_up" to "ITEM",
        "minecraft:dropped" to "ITEM", "minecraft:killed" to "ENTITY_TYPE", "minecraft:killed_by" to "ENTITY_TYPE", "minecraft:custom" to "CUSTOM",
    )

    fun load(version: Version, latch: AbstractLatch): Registries {
        val registries = Registries(version = version)
        registries.load(VanillaRelease(version.name).data.entries(), latch)
        EntityDataLayout.load(registries)
        return registries
    }

    private fun VanillaData.entries(): Map<String, Any> {
        fun ids(registry: String) = BuiltinRegistries[registry].entries.withIndex().associate { (id, entry) -> entry.toString() to mapOf("id" to id) }
        return mapOf(
            "blocks" to BlockStateTable.entries(),
            "items" to items(),
            "entities" to entities(),
            "sound_events" to ids("sound_event"),
            "particles" to ids("particle_type"),
            "status_effects" to ids("mob_effect"),
            "fluids" to ids("fluid"),
            "villager_professions" to ids("villager_profession"),
            "villager_types" to ids("villager_type"),
            "game_events" to GAME_EVENTS.withIndex().associate { "minecraft:${it.value}" to mapOf("id" to it.index) },
            "vibration_source" to ids("position_source_type"),
            "vibration_events" to ids("game_event"),
            "point_of_interest_types" to ids("point_of_interest_type"),
            "attributes" to ids("attribute"),
            "recipe_display" to ids("recipe_display"),
            "slot_display" to ids("slot_display"),
            "container_types" to ids("menu"),
            "argument_type" to ids("command_argument_type"),
            "data_component_types" to ids("data_component_type"),
            "potions" to ids("potion"),
            "entity_data_data_types" to ENTITY_DATA_TYPES,
            "statistics" to registries["minecraft:stat_type"]!!.filterKeys { it in STAT_UNITS }.mapValues { (id, protocolId) -> mapOf("id" to protocolId, "unit" to STAT_UNITS[id]!!) },
            "custom_statistics" to ids("custom_stat"),
            "misc" to mapOf(
                "fuel_time" to items.mapNotNull { (id, components) -> components["minecraft:cooking_fuel"]?.let { id to it.asInt() } }.toMap(),
                "item_components" to items.mapValues { (_, components) -> Jackson.MAPPER.convertValue(components, Map::class.java) },
            ),
        )
    }

    private fun VanillaData.entities(): Map<String, Map<String, Any>> {
        val table: Map<String, Map<String, Any>> = IntegratedAssets.DEFAULT[ENTITIES].readJson()
        return registries["minecraft:entity_type"]!!.mapValues { (id, registryId) -> mapOf("id" to registryId) + (table[id] ?: emptyMap()) }
    }

    private fun VanillaData.items() = registries["minecraft:item"]!!.mapValues { (id, registryId) ->
        val components = items[id]!!
        mapOf(
            "id" to registryId,
            "rarity" to (components["minecraft:rarity"]?.asText()?.let { Rarities.valueOf(it.uppercase()).ordinal } ?: 0),
            "max_stack_size" to (components["minecraft:max_stack_size"]?.asInt() ?: 64),
            "max_damage" to (components["minecraft:max_damage"]?.asInt() ?: 0),
            "components" to Jackson.MAPPER.convertValue(components, Map::class.java),
        ) + (components["minecraft:item_name"]?.get("translate")?.asText()?.let { mapOf("translation_key" to it) } ?: emptyMap())
    }
}
