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

package org.libreblock.protocol.versions

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.builtin.BuiltinData
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.protocol.DefaultPacketMapping
import org.libreblock.protocol.protocol.PacketDirections
import org.libreblock.protocol.protocol.ProtocolStates
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Id tables of specs `protocol/packet-changes`, `protocol/packets-login-configuration`, `protocol/packets-play-clientbound` and `protocol/packets-play-serverbound`. */
class PacketIdTableTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        private val DIRECTIONS = mapOf("clientbound" to PacketDirections.SERVER_TO_CLIENT, "serverbound" to PacketDirections.CLIENT_TO_SERVER)

        /** Play clientbound packets of older protocol versions only. */
        private val OLDER = setOf("add_experience_orb", "recipe")

        private val SPEC = mapOf(
            "handshake" to "serverbound" to listOf(
                "intention"
            ),
            "status" to "clientbound" to listOf(
                "status_response", "pong_response"
            ),
            "status" to "serverbound" to listOf(
                "status_request", "ping_request"
            ),
            "login" to "clientbound" to listOf(
                "login_disconnect", "key", "login_finished", "setup_compression", "custom_query", "cookie_request", "apply_options"
            ),
            "login" to "serverbound" to listOf(
                "hello", "key", "custom_query_answer", "login_acknowledged", "cookie_response", "options_applied"
            ),
            "configuration" to "clientbound" to listOf(
                "cookie_request", "custom_payload", "disconnect", "finish_configuration", "keep_alive", "ping", "reset_chat", "registry_data", "resource_pack_pop", "resource_pack_push",
                "post_effects", "store_cookie", "transfer", "update_enabled_features", "update_tags", "select_known_packs", "custom_report_details", "server_links", "clear_dialog", "show_dialog",
                "code_of_conduct", "commands"
            ),
            "configuration" to "serverbound" to listOf(
                "client_information", "cookie_response", "custom_payload", "finish_configuration", "keep_alive", "pong", "resource_pack", "select_known_packs", "custom_click_action",
                "accept_code_of_conduct"
            ),
            "play" to "clientbound" to listOf(
                "bundle_delimiter", "add_entity", "add_entity_motion", "animate", "award_stats", "block_changed_ack", "block_destruction", "block_entity_data", "block_event", "block_update",
                "boss_event", "change_difficulty", "chunk_batch_finished", "chunk_batch_start", "chunks_biomes", "clear_titles", "command_suggestions", "commands", "container_close",
                "container_set_content", "container_set_data", "container_set_slot", "cookie_request", "cooldown", "custom_chat_completions", "custom_payload", "damage_event", "debug/block_value",
                "debug/chunk_value", "debug/entity_value", "debug/event", "debug_sample", "delete_chat", "disconnect", "disguised_chat", "entity_event", "entity_position_sync", "explode",
                "add_transient_block", "forget_level_chunk", "game_event", "game_rule_values", "game_test_highlight_pos", "mount_screen_open", "hurt_animation", "initialize_border", "keep_alive",
                "level_chunk_with_light", "level_event", "level_particles", "light_update", "login", "low_disk_space_warning", "map_item_data", "merchant_offers", "move_entity_pos",
                "move_entity_pos_rot", "move_minecart_along_track", "move_entity_rot", "move_vehicle", "open_book", "open_screen", "open_sign_editor", "ping", "pong_response",
                "place_ghost_recipe", "player_abilities", "player_chat", "player_combat_end", "player_combat_enter", "player_combat_kill", "player_info_remove", "player_info_update",
                "player_look_at", "player_position", "player_rotation", "recipe_book_add", "recipe_book_remove", "recipe_book_settings", "remove_entities", "remove_mob_effect", "reset_score",
                "resource_pack_pop", "resource_pack_push", "post_effects", "respawn", "rotate_head", "section_blocks_update", "select_advancements_tab", "server_data", "set_action_bar_text",
                "set_border_center", "set_border_lerp_size", "set_border_size", "set_border_warning_delay", "set_border_warning_distance", "set_camera", "set_chunk_cache_center",
                "set_chunk_cache_radius", "set_cursor_item", "set_default_spawn_position", "set_display_objective", "set_entity_data", "set_entity_link", "set_entity_motion", "set_equipment",
                "set_experience", "set_health", "set_held_slot", "set_objective", "set_passengers", "set_player_inventory", "set_player_team", "set_score", "set_simulation_distance",
                "set_subtitle_text", "set_time", "set_title_text", "set_titles_animation", "sound_entity", "sound", "start_configuration", "stop_sound", "store_cookie", "swing_animation",
                "system_chat", "tab_list", "tag_query", "take_item_entity", "teleport_entity", "test_instance_block_status", "ticking_state", "ticking_step", "transfer", "update_advancements",
                "update_attributes", "update_mob_effect", "update_recipes", "update_tags", "projectile_power", "custom_report_details", "server_links", "waypoint", "clear_dialog", "show_dialog"
            ),
            "play" to "serverbound" to listOf(
                "accept_teleportation", "attack", "block_entity_tag_query", "bundle_item_selected", "change_difficulty", "change_game_mode", "chat_ack", "chat_command", "chat_command_signed",
                "chat", "chat_session_update", "chunk_batch_received", "client_command", "client_tick_end", "client_information", "command_suggestion", "configuration_acknowledged",
                "container_button_click", "container_click", "container_close", "container_slot_state_changed", "cookie_response", "custom_payload", "debug_subscription_request", "edit_book",
                "entity_tag_query", "interact", "jigsaw_generate", "keep_alive", "lock_difficulty", "move_player_pos", "move_player_pos_rot", "move_player_rot", "move_player_status_only",
                "move_vehicle", "paddle_boat", "pick_item_from_block", "pick_item_from_entity", "ping_request", "place_recipe", "player_abilities", "player_action", "player_command",
                "player_input", "player_loaded", "pong", "punch", "recipe_book_change_settings", "recipe_book_seen_recipe", "rename_item", "resource_pack", "seen_advancements", "select_trade",
                "set_beacon", "set_carried_item", "set_command_block", "set_command_minecart", "set_creative_mode_slot", "set_game_rule", "set_jigsaw_block", "set_structure_block",
                "set_test_block", "sign_update", "spectator_action", "teleport_to_entity", "test_instance_block_action", "use_item_on", "use_item", "custom_click_action"
            ),
        )
    }

    private val table: Map<String, Map<String, List<String>>> = BuiltinData.read(VersionLoader.PACKET_IDS)
    private val mapping = VersionLoader.mapping(table).let { (s2c, c2s) -> mapOf(PacketDirections.SERVER_TO_CLIENT to s2c, PacketDirections.CLIENT_TO_SERVER to c2s) }

    private fun name(state: ProtocolStates, direction: PacketDirections, id: Int) = mapping[direction]!![state, id]?.name

    @Test
    fun `every state and direction matches the specs`() {
        assertEquals(SPEC.keys, table.flatMap { (state, directions) -> directions.keys.map { state to it } }.toSet())
        for ((key, names) in SPEC) assertEquals(names, table[key.first]!![key.second], "${key.first} ${key.second}")
        assertEquals(listOf(1, 2, 2, 7, 6, 22, 10, 145, 69), SPEC.values.map { it.size })
    }

    @Test
    fun `no gaps or duplicates`() {
        for ((state, directions) in table) for ((direction, names) in directions) {
            val protocolState = ProtocolStates[state]
            val ids = mapping[DIRECTIONS[direction]!!]!!
            assertEquals(names.size, names.toSet().size, "$state $direction")
            for ((id, name) in names.withIndex()) {
                val type = DefaultPackets[ids.direction][protocolState]?.get(name) ?: continue
                assertEquals(type, ids[protocolState, id], "$state $direction $id")
                assertEquals(id, ids[protocolState, type], "$state $direction $name")
            }
            assertNull(ids[protocolState, names.size])
            assertNull(ids[protocolState, -1])
        }
    }

    @Test
    fun `every packet we implement has an id and every id a packet`() {
        for ((bound, direction) in DIRECTIONS) for ((state, registry) in DefaultPackets[direction]) {
            val names = table[state.name.lowercase()]?.get(bound).orEmpty()
            assertEquals(names.toSet(), registry.names - OLDER, "$state $bound")
        }
    }

    @Test
    fun `fixed mapping agrees with the table`() {
        for ((direction, fixed) in mapOf(PacketDirections.SERVER_TO_CLIENT to DefaultPacketMapping.S2C_PACKET_MAPPING, PacketDirections.CLIENT_TO_SERVER to DefaultPacketMapping.C2S_PACKET_MAPPING)) {
            for (state in arrayOf(ProtocolStates.HANDSHAKE, ProtocolStates.STATUS, ProtocolStates.LOGIN)) {
                val registry = DefaultPackets[direction][state] ?: continue
                for (name in registry.names) assertEquals(fixed[state, registry[name]!!], mapping[direction]!![state, registry[name]!!], "$state $direction $name")
            }
        }
    }

    @Test
    fun `spec ids`() {
        assertEquals("intention", name(ProtocolStates.HANDSHAKE, PacketDirections.CLIENT_TO_SERVER, 0))
        assertEquals("apply_options", name(ProtocolStates.LOGIN, PacketDirections.SERVER_TO_CLIENT, 6))
        assertEquals("options_applied", name(ProtocolStates.LOGIN, PacketDirections.CLIENT_TO_SERVER, 5))
        assertEquals("commands", name(ProtocolStates.CONFIGURATION, PacketDirections.SERVER_TO_CLIENT, 21))
        assertEquals("accept_code_of_conduct", name(ProtocolStates.CONFIGURATION, PacketDirections.CLIENT_TO_SERVER, 9))
        assertEquals("commands", name(ProtocolStates.PLAY, PacketDirections.SERVER_TO_CLIENT, 17))
        assertEquals("start_configuration", name(ProtocolStates.PLAY, PacketDirections.SERVER_TO_CLIENT, 121))
        assertEquals("show_dialog", name(ProtocolStates.PLAY, PacketDirections.SERVER_TO_CLIENT, 144))
        assertEquals("custom_click_action", name(ProtocolStates.PLAY, PacketDirections.CLIENT_TO_SERVER, 68))
        assertNull(name(ProtocolStates.CONFIGURATION, PacketDirections.SERVER_TO_CLIENT, 22))
        assertNull(name(ProtocolStates.CONFIGURATION, PacketDirections.CLIENT_TO_SERVER, 10))
    }
}
