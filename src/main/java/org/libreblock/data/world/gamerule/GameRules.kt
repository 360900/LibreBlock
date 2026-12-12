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

package org.libreblock.data.world.gamerule

import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException

/** The built-in game rules and the in-world game rules screen's working set (spec ui/world-options-remote part B). */
object GameRules {
    enum class Category {
        CHAT, DROPS, MISC, MOBS, PLAYER, SPAWNING, UPDATES;

        val key = "gamerule.category.minecraft.${name.lowercase()}"
    }

    class Rule(path: String, val category: Category, val default: Any, val min: Int = Int.MIN_VALUE, val max: Int = Int.MAX_VALUE, val feature: ResourceLocation? = null) {
        val identifier = minecraft(path)
        val key = "gamerule.minecraft.$path"
        val description = "$key.description"

        /** The rule id as shown: the path for the `minecraft` namespace. */
        val id get() = identifier.path

        /** Statement 16 step 3: the whole text must be a boolean, or an integer within the bounds. */
        fun parse(text: String): Any? {
            if (default is Boolean) return when (text) {
                "true" -> true
                "false" -> false
                else -> null
            }
            if (text.isEmpty() || text.any { it !in '0'..'9' && it != '-' && it != '.' }) return null
            return text.toIntOrNull()?.takeIf { it in min..max }
        }

        /** A stored value (boolean, number or text) as this rule's type, null when it does not fit. */
        fun value(raw: Any): Any? = when {
            raw is String -> parse(raw)
            default is Boolean -> raw as? Boolean ?: (raw as? Number)?.let { it.toInt() != 0 }
            else -> (raw as? Number)?.toInt()?.takeIf { it in min..max }
        }
    }

    val RULES = listOf(
        Rule("command_block_output", Category.CHAT, true),
        Rule("log_admin_commands", Category.CHAT, true),
        Rule("send_command_feedback", Category.CHAT, true),
        Rule("show_advancement_messages", Category.CHAT, true),
        Rule("show_death_messages", Category.CHAT, true),
        Rule("block_drops", Category.DROPS, true),
        Rule("block_explosion_drop_decay", Category.DROPS, true),
        Rule("entity_drops", Category.DROPS, true),
        Rule("mob_drops", Category.DROPS, true),
        Rule("mob_explosion_drop_decay", Category.DROPS, true),
        Rule("projectiles_can_break_blocks", Category.DROPS, true),
        Rule("tnt_explosion_drop_decay", Category.DROPS, false),
        Rule("allow_entering_nether_using_portals", Category.MISC, true),
        Rule("command_blocks_work", Category.MISC, true),
        Rule("global_sound_events", Category.MISC, true),
        Rule("max_block_modifications", Category.MISC, 32768, min = 1),
        Rule("max_command_forks", Category.MISC, 65536, min = 0),
        Rule("max_command_sequence_length", Category.MISC, 65536, min = 0),
        Rule("max_minecart_speed", Category.MISC, 8, min = 1, max = 1000, feature = AbstractMinecart.MINECART_IMPROVEMENTS),
        Rule("reduced_debug_info", Category.MISC, false),
        Rule("spawner_blocks_work", Category.MISC, true),
        Rule("tnt_explodes", Category.MISC, true),
        Rule("forgive_dead_players", Category.MOBS, true),
        Rule("max_entity_cramming", Category.MOBS, 24, min = 0),
        Rule("mob_griefing", Category.MOBS, true),
        Rule("raids", Category.MOBS, true),
        Rule("universal_anger", Category.MOBS, false),
        Rule("drowning_damage", Category.PLAYER, true),
        Rule("elytra_movement_check", Category.PLAYER, true),
        Rule("ender_pearls_vanish_on_death", Category.PLAYER, true),
        Rule("fall_damage", Category.PLAYER, true),
        Rule("fire_damage", Category.PLAYER, true),
        Rule("freeze_damage", Category.PLAYER, true),
        Rule("immediate_respawn", Category.PLAYER, false),
        Rule("keep_inventory", Category.PLAYER, false),
        Rule("limited_crafting", Category.PLAYER, false),
        Rule("locator_bar", Category.PLAYER, true),
        Rule("natural_health_regeneration", Category.PLAYER, true),
        Rule("player_movement_check", Category.PLAYER, true),
        Rule("players_nether_portal_creative_delay", Category.PLAYER, 0, min = 0),
        Rule("players_nether_portal_default_delay", Category.PLAYER, 80, min = 0),
        Rule("players_sleeping_percentage", Category.PLAYER, 100, min = 0),
        Rule("pvp", Category.PLAYER, true),
        Rule("respawn_radius", Category.PLAYER, 10, min = 0),
        Rule("spectators_generate_chunks", Category.PLAYER, true),
        Rule("spawn_mobs", Category.SPAWNING, true),
        Rule("spawn_monsters", Category.SPAWNING, true),
        Rule("spawn_patrols", Category.SPAWNING, true),
        Rule("spawn_phantoms", Category.SPAWNING, true),
        Rule("spawn_wandering_traders", Category.SPAWNING, true),
        Rule("spawn_wardens", Category.SPAWNING, true),
        Rule("advance_time", Category.UPDATES, true),
        Rule("advance_weather", Category.UPDATES, true),
        Rule("fire_spread_radius_around_player", Category.UPDATES, 128, min = -1),
        Rule("lava_source_conversion", Category.UPDATES, false),
        Rule("max_snow_accumulation_height", Category.UPDATES, 1, min = 0, max = 8),
        Rule("random_tick_speed", Category.UPDATES, 3, min = 0),
        Rule("spread_vines", Category.UPDATES, true),
        Rule("water_source_conversion", Category.UPDATES, true),
    )
    private val BY_ID = RULES.associateBy { it.identifier }

    operator fun get(identifier: ResourceLocation) = BY_ID[identifier]

    /** Statement 14: every rule the connection's feature flags enable. */
    fun enabled(features: Collection<ResourceLocation>) = RULES.filter { it.feature == null || it.feature in features }

    fun format(value: Any) = value.toString()

    sealed interface Entry {
        data class Header(val category: Category) : Entry
        data class Rule(val rule: GameRules.Rule) : Entry
    }

    /** The working values of one game rules screen (statements 14, 16, 18, 19 and 20). */
    class Edits(rules: List<Rule>) {
        val working: MutableMap<Rule, Any> = rules.associateWithTo(LinkedHashMap()) { it.default }
        private val initial: MutableMap<Rule, Any> = HashMap()
        val shown: MutableSet<Rule> = LinkedHashSet()
        val invalid: MutableSet<Any> = HashSet()
        var received = false
            private set

        fun tracked(rule: Rule) = rule in initial

        /** A known rule the working set lacks fails the reply, as a packet handling error. */
        fun check(values: Map<ResourceLocation, String>) {
            for (id in values.keys) {
                val rule = GameRules[id] ?: continue
                if (rule !in working) throw PacketHandleException(IllegalStateException("Game rule $id is not enabled"))
            }
        }

        /** Statement 16. */
        fun receive(values: Map<ResourceLocation, String>) {
            received = true
            for ((id, text) in values) {
                val rule = GameRules[id]?.takeIf { it in working } ?: continue
                shown += rule
                val value = rule.parse(text) ?: continue
                initial[rule] = value
                working[rule] = value
            }
        }

        /** Statement 17 steps 1 and 2: categories in id order, each followed by its rules ordered by translation key. */
        fun entries(matches: (Rule) -> Boolean = { true }): List<Entry> {
            val list = ArrayList<Entry>()
            for ((category, rules) in shown.filter(matches).groupBy { it.category }.toSortedMap()) {
                list += Entry.Header(category)
                for (rule in rules.sortedBy { it.key }) list += Entry.Rule(rule)
            }
            return list
        }

        val pending get() = initial.any { (rule, value) -> working[rule] != value }

        /** Statement 19: every tracked rule whose working value differs. */
        fun changes(): Map<ResourceLocation, String> = initial.filter { (rule, value) -> working[rule] != value }.entries.associate { (rule, _) -> rule.identifier to format(working[rule]!!) }

        val done get() = invalid.isEmpty()
    }

    /** Statement 18: the filter matches the id, the name, the category label or an existing description, all lowercased locale-independently. */
    fun matches(filter: String, vararg texts: String?) = filter.isEmpty() || texts.any { it != null && filter in it.lowercase() }

    fun filter(text: String) = text.lowercase()
}
