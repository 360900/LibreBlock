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

package org.libreblock.data.language

/** The bundled languages name most game rules by their older keys. This is for those files only: packs and servers use the keys they mean. */
object GameRuleNames {
    private val CATEGORIES = listOf("chat", "drops", "misc", "mobs", "player", "spawning", "updates")

    /** Older name to rule, only where both mean the same: `disableRaids` is the opposite of `raids`. */
    private val RULES = mapOf(
        "allowEnteringNetherUsingPortals" to "allow_entering_nether_using_portals",
        "announceAdvancements" to "show_advancement_messages",
        "blockExplosionDropDecay" to "block_explosion_drop_decay",
        "commandBlockOutput" to "command_block_output",
        "commandBlocksEnabled" to "command_blocks_work",
        "commandModificationBlockLimit" to "max_block_modifications",
        "doDaylightCycle" to "advance_time",
        "doEntityDrops" to "entity_drops",
        "doImmediateRespawn" to "immediate_respawn",
        "doInsomnia" to "spawn_phantoms",
        "doLimitedCrafting" to "limited_crafting",
        "doMobLoot" to "mob_drops",
        "doMobSpawning" to "spawn_mobs",
        "doPatrolSpawning" to "spawn_patrols",
        "doTileDrops" to "block_drops",
        "doTraderSpawning" to "spawn_wandering_traders",
        "doVinesSpread" to "spread_vines",
        "doWardenSpawning" to "spawn_wardens",
        "doWeatherCycle" to "advance_weather",
        "drowningDamage" to "drowning_damage",
        "enderPearlsVanishOnDeath" to "ender_pearls_vanish_on_death",
        "fallDamage" to "fall_damage",
        "fireDamage" to "fire_damage",
        "forgiveDeadPlayers" to "forgive_dead_players",
        "freezeDamage" to "freeze_damage",
        "globalSoundEvents" to "global_sound_events",
        "keepInventory" to "keep_inventory",
        "lavaSourceConversion" to "lava_source_conversion",
        "locatorBar" to "locator_bar",
        "logAdminCommands" to "log_admin_commands",
        "maxCommandChainLength" to "max_command_sequence_length",
        "maxCommandForkCount" to "max_command_forks",
        "maxEntityCramming" to "max_entity_cramming",
        "minecartMaxSpeed" to "max_minecart_speed",
        "mobExplosionDropDecay" to "mob_explosion_drop_decay",
        "mobGriefing" to "mob_griefing",
        "naturalRegeneration" to "natural_health_regeneration",
        "playersNetherPortalCreativeDelay" to "players_nether_portal_creative_delay",
        "playersNetherPortalDefaultDelay" to "players_nether_portal_default_delay",
        "playersSleepingPercentage" to "players_sleeping_percentage",
        "projectilesCanBreakBlocks" to "projectiles_can_break_blocks",
        "pvp" to "pvp",
        "randomTickSpeed" to "random_tick_speed",
        "reducedDebugInfo" to "reduced_debug_info",
        "sendCommandFeedback" to "send_command_feedback",
        "showDeathMessages" to "show_death_messages",
        "snowAccumulationHeight" to "max_snow_accumulation_height",
        "spawnMonsters" to "spawn_monsters",
        "spawnRadius" to "respawn_radius",
        "spawnerBlocksEnabled" to "spawner_blocks_work",
        "spectatorsGenerateChunks" to "spectators_generate_chunks",
        "tntExplodes" to "tnt_explodes",
        "tntExplosionDropDecay" to "tnt_explosion_drop_decay",
        "universalAnger" to "universal_anger",
        "waterSourceConversion" to "water_source_conversion",
    )

    private val KEYS = CATEGORIES.associate { "gamerule.category.$it" to "gamerule.category.minecraft.$it" } +
        RULES.flatMap { (old, rule) -> listOf("", ".description").map { "gamerule.$old$it" to "gamerule.minecraft.$rule$it" } }

    /** Adds the names under the current keys to the texts of a bundled file; those it has already stay. */
    fun add(bundled: MutableMap<String, String>) {
        for ((old, key) in KEYS) if (key !in bundled) bundled[key] = bundled[old] ?: continue
    }

    /** The game's list renames old keys over the current ones: where the text of the old key is a [bundled] one, the text [loaded] for the current key stays. */
    fun restore(texts: MutableMap<String, String>, loaded: Map<String, String>, bundled: Set<String>) {
        for ((old, key) in KEYS) if (old in bundled) texts[key] = loaded[key] ?: continue
    }
}
