/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.registry

import org.libreblock.protocol.packets.c2s.common.CookieResponseC2SP
import org.libreblock.protocol.packets.c2s.common.HeartbeatC2SP
import org.libreblock.protocol.packets.c2s.common.PongC2SP
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP
import org.libreblock.protocol.packets.c2s.configuration.AcceptCodeOfConductC2SP
import org.libreblock.protocol.packets.c2s.configuration.KnownPacksC2SP
import org.libreblock.protocol.packets.c2s.configuration.ReadyC2SP
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.login.ChannelC2SP
import org.libreblock.protocol.packets.c2s.login.ConfigureC2SP
import org.libreblock.protocol.packets.c2s.login.EncryptionC2SP
import org.libreblock.protocol.packets.c2s.login.OptionsAppliedC2SP
import org.libreblock.protocol.packets.c2s.login.StartC2SP
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP
import org.libreblock.protocol.packets.c2s.play.DebugSubscriptionRequestC2SP
import org.libreblock.protocol.packets.c2s.play.ModListC2SP
import org.libreblock.protocol.packets.c2s.play.NextChunkBatchC2SP
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.c2s.play.ReconfigureC2SP
import org.libreblock.protocol.packets.c2s.play.SessionDataC2SP
import org.libreblock.protocol.packets.c2s.play.SetGameRuleC2SP
import org.libreblock.protocol.packets.c2s.play.TradeC2SP
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementCloseTabC2SP
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementOpenTabC2SP
import org.libreblock.protocol.packets.c2s.play.block.*
import org.libreblock.protocol.packets.c2s.play.block.SetTestBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.TestInstanceBlockActionC2SP
import org.libreblock.protocol.packets.c2s.play.chat.*
import org.libreblock.protocol.packets.c2s.play.chat.ChatCommandSignedC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerSlotStateChangedC2SP
import org.libreblock.protocol.packets.c2s.play.difficulty.DifficultyC2SP
import org.libreblock.protocol.packets.c2s.play.difficulty.LockDifficultyC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityNbtC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntitySpectateC2SP
import org.libreblock.protocol.packets.c2s.play.entity.SpectatorActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.AttackC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityEmptyInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.*
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.SteerBoatC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.VehicleInputC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.*
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.libreblock.protocol.packets.c2s.play.item.BookC2SP
import org.libreblock.protocol.packets.c2s.play.item.BundleItemSelectedC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemPickC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.CraftingRecipeC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.DisplayedRecipeC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.RecipeBookC2SP
import org.libreblock.protocol.packets.c2s.status.PingC2SP
import org.libreblock.protocol.packets.c2s.status.StatusRequestC2SP
import org.libreblock.protocol.packets.s2c.common.*
import org.libreblock.protocol.packets.s2c.common.ClearDialogS2CP
import org.libreblock.protocol.packets.s2c.common.CookieRequestS2CP
import org.libreblock.protocol.packets.s2c.common.CustomReportDetailsS2CP
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.packets.s2c.common.ShowDialogS2CP
import org.libreblock.protocol.packets.s2c.common.StoreCookieS2CP
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.packets.s2c.common.resourcepack.RemoveResourcepackS2CP
import org.libreblock.protocol.packets.s2c.common.resourcepack.ResourcepackS2CP
import org.libreblock.protocol.packets.s2c.configuration.CodeOfConductS2CP
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP
import org.libreblock.protocol.packets.s2c.configuration.ReadyS2CP
import org.libreblock.protocol.packets.s2c.configuration.ResetChatS2CP
import org.libreblock.protocol.packets.s2c.configuration.RegistriesS2CP
import org.libreblock.protocol.packets.s2c.configuration.ShowDialogS2CP as ConfigurationShowDialogS2CP
import org.libreblock.protocol.packets.s2c.login.ChannelS2CP
import org.libreblock.protocol.packets.s2c.login.EncryptionS2CP
import org.libreblock.protocol.packets.s2c.login.ApplyOptionsS2CP
import org.libreblock.protocol.packets.s2c.login.SuccessS2CP
import org.libreblock.protocol.packets.s2c.play.*
import org.libreblock.protocol.packets.s2c.play.LowDiskSpaceWarningS2CP
import org.libreblock.protocol.packets.s2c.play.advancement.AdvancementTabS2CP
import org.libreblock.protocol.packets.s2c.play.advancement.AdvancementsS2CP
import org.libreblock.protocol.packets.s2c.play.block.*
import org.libreblock.protocol.packets.s2c.play.block.AddTransientBlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.TestInstanceBlockStatusS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.*
import org.libreblock.protocol.packets.s2c.play.block.chunk.batch.ChunkBatchDoneS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.batch.ChunkBatchStartS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.light.ChunkLightS2CP
import org.libreblock.protocol.packets.s2c.play.border.*
import org.libreblock.protocol.packets.s2c.play.bossbar.BossbarS2CF
import org.libreblock.protocol.packets.s2c.play.chat.*
import org.libreblock.protocol.packets.s2c.play.combat.EndCombatEventS2CP
import org.libreblock.protocol.packets.s2c.play.combat.EnterCombatEventS2CP
import org.libreblock.protocol.packets.s2c.play.combat.KillCombatEventS2CP
import org.libreblock.protocol.packets.s2c.play.container.*
import org.libreblock.protocol.packets.s2c.play.container.SetCursorItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.SetPlayerInventoryS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugBlockValueS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugChunkValueS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugEntityValueS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugEventS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugSampleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.*
import org.libreblock.protocol.packets.s2c.play.entity.ProjectilePowerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.SwingAnimationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.effect.EntityEffectS2CP
import org.libreblock.protocol.packets.s2c.play.entity.effect.EntityRemoveEffectS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.*
import org.libreblock.protocol.packets.s2c.play.entity.move.EntityPositionSyncS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveMinecartAlongTrackS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityAttachS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityPassengerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.player.*
import org.libreblock.protocol.packets.s2c.play.entity.spawn.*
import org.libreblock.protocol.packets.s2c.play.item.BookS2CP
import org.libreblock.protocol.packets.s2c.play.item.CompassPositionS2CP
import org.libreblock.protocol.packets.s2c.play.item.CraftingRecipeS2CP
import org.libreblock.protocol.packets.s2c.play.item.ItemCooldownS2CP
import org.libreblock.protocol.packets.s2c.play.map.MapS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipeBookAddS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipeBookRemoveS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipeBookSettingsS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.UnlockRecipesS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.ObjectivePositionS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.ObjectiveS2CF
import org.libreblock.protocol.packets.s2c.play.scoreboard.score.PutScoreboardScoreS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.score.RemoveScoreboardScoreS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.TeamsS2CF
import org.libreblock.protocol.packets.s2c.play.sign.SignEditorS2CP
import org.libreblock.protocol.packets.s2c.play.sound.EntitySoundS2CP
import org.libreblock.protocol.packets.s2c.play.sound.SoundEventS2CP
import org.libreblock.protocol.packets.s2c.play.sound.StopSoundS2CP
import org.libreblock.protocol.packets.s2c.play.tab.TabListRemoveS2CP
import org.libreblock.protocol.packets.s2c.play.tab.TabListS2CP
import org.libreblock.protocol.packets.s2c.play.tab.TabListTextS2CP
import org.libreblock.protocol.packets.s2c.play.tick.TickRateS2CP
import org.libreblock.protocol.packets.s2c.play.tick.TickStepS2CP
import org.libreblock.protocol.packets.s2c.play.title.*
import org.libreblock.protocol.packets.s2c.play.world.*
import org.libreblock.protocol.packets.s2c.play.world.GameRuleValuesS2CP
import org.libreblock.protocol.packets.s2c.play.world.GameTestHighlightPosS2CP
import org.libreblock.protocol.packets.s2c.play.world.PostEffectsS2CP
import org.libreblock.protocol.packets.s2c.play.world.WaypointS2CP
import org.libreblock.protocol.packets.s2c.status.PongS2CP
import org.libreblock.protocol.packets.s2c.status.StatusS2CP
import org.libreblock.protocol.protocol.PacketDirections
import org.libreblock.protocol.protocol.ProtocolStates

object DefaultPackets {
    val C2S = mapOf(
        ProtocolStates.HANDSHAKE to PacketRegistry(threadSafe = false, extra = PacketExtraHandler.Disconnect).apply {
            register("intention", HandshakeC2SP::class)
        },
        ProtocolStates.STATUS to PacketRegistry(threadSafe = false, extra = PacketExtraHandler.Disconnect).apply {
            register("ping_request", PingC2SP::class)
            register("status_request", StatusRequestC2SP::class)
        },
        ProtocolStates.LOGIN to PacketRegistry(threadSafe = false, extra = PacketExtraHandler.Disconnect).apply {
            register("custom_query_answer", ChannelC2SP::class)
            register("key", EncryptionC2SP::class)
            register("hello", StartC2SP::class)
            register("login_acknowledged", ConfigureC2SP::class)
            register("options_applied", OptionsAppliedC2SP::class)
            register("cookie_response", CookieResponseC2SP::class)
        },
        ProtocolStates.CONFIGURATION to PacketRegistry(threadSafe = false, extra = PacketExtraHandler.Disconnect).apply {
            register("custom_payload", org.libreblock.protocol.packets.c2s.common.ChannelC2SP::class)
            register("custom_payload", ModListC2SP::class)
            register("keep_alive", HeartbeatC2SP::class)
            register("pong", PongC2SP::class)
            register("resource_pack", ResourcepackC2SP::class)
            register("client_information", SettingsC2SP::class)
            register("cookie_response", CookieResponseC2SP::class)

            register("finish_configuration", ReadyC2SP::class)
            register("select_known_packs", KnownPacksC2SP::class)
            register("custom_click_action", CustomClickActionC2SP::class)
            register("accept_code_of_conduct", AcceptCodeOfConductC2SP::class)
        },
        ProtocolStates.PLAY to PacketRegistry(threadSafe = true).apply {
            register("custom_payload", org.libreblock.protocol.packets.c2s.common.ChannelC2SP::class, threadSafe = false)
            register("custom_payload", ModListC2SP::class, threadSafe = false)
            register("cookie_response", CookieResponseC2SP::class)
            register("keep_alive", HeartbeatC2SP::class)
            register("pong", PongC2SP::class)
            register("resource_pack", ResourcepackC2SP::class)
            register("client_information", SettingsC2SP::class)

            register("seen_advancements", AdvancementCloseTabC2SP::class)
            register("seen_advancements", AdvancementOpenTabC2SP::class)

            register("rename_item", AnvilItemNameC2SP::class)
            register("set_beacon", BeaconEffectC2SP::class)
            register("use_item_on", BlockInteractC2SP::class)
            register("block_entity_tag_query", BlockNbtC2SP::class)
            register("set_command_block", CommandBlockC2SP::class)
            register("jigsaw_generate", GenerateStructureC2SP::class)
            register("set_jigsaw_block", JigsawBlockC2SP::class)
            register("set_command_minecart", MinecartCommandBlockC2SP::class)
            register("sign_update", SignTextC2SP::class)
            register("set_structure_block", StructureBlockC2SP::class)

            register("chat_command", CommandC2SP::class, threadSafe = false)
            register("command_suggestion", CommandSuggestionsC2SP::class, threadSafe = false)
            register("chat_ack", MessageAcknowledgementC2SP::class, threadSafe = false)
            register("chat", SignedChatMessageC2SP::class, threadSafe = false)

            register("container_close", CloseContainerC2SP::class)
            register("container_button_click", ContainerButtonC2SP::class)
            register("container_click", ContainerClickC2SP::class)

            register("change_difficulty", DifficultyC2SP::class)
            register("lock_difficulty", LockDifficultyC2SP::class)

            register("interact", EntityEmptyInteractC2SP::class)
            register("interact", EntityInteractPositionC2SP::class)
            register("attack", AttackC2SP::class)
            register("bundle_item_selected", BundleItemSelectedC2SP::class)
            register("change_game_mode", ChangeGameModeC2SP::class)
            register("chat_command_signed", ChatCommandSignedC2SP::class, threadSafe = false)
            register("client_tick_end", ClientTickEndC2SP::class, threadSafe = false)
            register("container_slot_state_changed", ContainerSlotStateChangedC2SP::class)
            register("debug_subscription_request", DebugSubscriptionRequestC2SP::class)
            register("pick_item_from_entity", PickItemFromEntityC2SP::class)
            register("player_loaded", PlayerLoadedC2SP::class, threadSafe = false)
            register("punch", PunchC2SP::class)
            register("set_game_rule", SetGameRuleC2SP::class)
            register("set_test_block", SetTestBlockC2SP::class)
            register("spectator_action", SpectatorActionC2SP::class)
            register("test_instance_block_action", TestInstanceBlockActionC2SP::class)
            register("custom_click_action", CustomClickActionC2SP::class)

            register("move_vehicle", MoveVehicleC2SP::class)
            register("paddle_boat", SteerBoatC2SP::class)
            register("player_input", VehicleInputC2SP::class)

            register("accept_teleportation", ConfirmTeleportC2SP::class)
            register("move_player_status_only", GroundChangeC2SP::class)
            register("move_player_pos", PositionC2SP::class)
            register("move_player_pos_rot", PositionRotationC2SP::class)
            register("move_player_rot", RotationC2SP::class)

            register("client_command", ClientActionC2SP::class)
            register("set_carried_item", HotbarSlotC2SP::class)
            register("player_action", PlayerActionC2SP::class)
            register("player_abilities", ToggleFlyC2SP::class)

            register("player_command", EntityActionC2SP::class)
            register("entity_tag_query", EntityNbtC2SP::class)
            register("teleport_to_entity", EntitySpectateC2SP::class)

            register("edit_book", BookC2SP::class)
            register("pick_item_from_block", ItemPickC2SP::class)
            register("set_creative_mode_slot", ItemStackCreateC2SP::class)
            register("use_item", UseItemC2SP::class)

            register("place_recipe", CraftingRecipeC2SP::class)
            register("recipe_book_seen_recipe", DisplayedRecipeC2SP::class)
            register("recipe_book_change_settings", RecipeBookC2SP::class)

            register("chunk_batch_received", NextChunkBatchC2SP::class)
            register("ping_request", org.libreblock.protocol.packets.c2s.play.PingC2SP::class)
            register("configuration_acknowledged", ReconfigureC2SP::class)
            register("chat_session_update", SessionDataC2SP::class)
            register("select_trade", TradeC2SP::class)
        },
    )

    val S2C = mapOf(
        ProtocolStates.STATUS to PacketRegistry(threadSafe = false, extra = PacketExtraHandler.Disconnect).apply {
            register("pong_response", PongS2CP::class, ::PongS2CP)
            register("status_response", StatusS2CP::class, ::StatusS2CP)
        },
        ProtocolStates.LOGIN to PacketRegistry(threadSafe = false, extra = PacketExtraHandler.Disconnect).apply {
            registerPlay("custom_query", ::ChannelS2CP, ChannelS2CP::class)
            registerPlay("setup_compression", ::CompressionS2CP, CompressionS2CP::class)
            registerPlay("key", ::EncryptionS2CP, EncryptionS2CP::class)
            registerPlay("cookie_request", ::CookieRequestS2CP, CookieRequestS2CP::class, immediate = true)
            registerPlay("login_disconnect", ::KickS2CP, KickS2CP::class)
            registerPlay("login_finished", ::SuccessS2CP, SuccessS2CP::class)
            registerPlay("apply_options", ::ApplyOptionsS2CP, ApplyOptionsS2CP::class)
        },
        ProtocolStates.CONFIGURATION to PacketRegistry(threadSafe = false, extra = PacketExtraHandler.Disconnect).apply {
            registerPlay("custom_payload", { org.libreblock.protocol.packets.s2c.common.ChannelS2CP(it) })
            registerPlay("update_enabled_features", ::FeaturesS2CP)
            registerPlay("keep_alive", ::HeartbeatS2CP, immediate = true)
            registerPlay("disconnect", ::KickS2CP)
            registerPlay("ping", ::PingS2CP)
            registerPlay("resource_pack_pop", ::RemoveResourcepackS2CP)
            registerPlay("resource_pack_push", ::ResourcepackS2CP)
            registerPlay("update_tags", ::TagsS2CP)
            registerPlay("cookie_request", ::CookieRequestS2CP)

            registerPlay("finish_configuration", ::ReadyS2CP)
            registerPlay("registry_data", ::RegistriesS2CP)
            registerPlay("select_known_packs", ::KnownPacksS2CP)
            registerPlay("reset_chat", ::ResetChatS2CP)
            registerPlay("store_cookie", ::StoreCookieS2CP)
            registerPlay("transfer", ::TransferS2CP)
            registerPlay("custom_report_details", ::CustomReportDetailsS2CP)
            registerPlay("server_links", ::ServerLinksS2CP)
            registerPlay("clear_dialog", ::ClearDialogS2CP)
            registerPlay("show_dialog", ::ConfigurationShowDialogS2CP)
            registerPlay("code_of_conduct", ::CodeOfConductS2CP)
            registerPlay("commands", ::CommandsS2CP)
            registerPlay("post_effects", { PostEffectsS2CP(it, configuration = true) })
        },
        ProtocolStates.PLAY to PacketRegistry(threadSafe = true).apply {
            registerPlay("custom_payload", { org.libreblock.protocol.packets.s2c.common.ChannelS2CP(it) }, threadSafe = false)
            registerPlay("keep_alive", ::HeartbeatS2CP, threadSafe = false, immediate = true)
            registerPlay("disconnect", ::KickS2CP, threadSafe = false, barrier = true)
            registerPlay("cookie_request", ::CookieRequestS2CP, threadSafe = false)
            registerPlay("ping", ::PingS2CP, threadSafe = false)
            registerPlay("resource_pack_pop", ::RemoveResourcepackS2CP)
            registerPlay("resource_pack_push", ::ResourcepackS2CP)
            registerPlay("update_tags", ::TagsS2CP, threadSafe = false, barrier = true)

            registerPlay("update_advancements", ::AdvancementsS2CP, threadSafe = false)
            registerPlay("select_advancements_tab", ::AdvancementTabS2CP, threadSafe = false)

            registerPlay("block_event", ::BlockActionS2CP, threadSafe = false)
            registerPlay("block_destruction", ::BlockBreakAnimationS2CP, threadSafe = false)
            registerPlay("block_changed_ack", ::BlockBreakS2CP, threadSafe = false)
            registerPlay("block_entity_data", ::BlockDataS2CP, threadSafe = false)
            registerPlay("block_update", ::BlockS2CP, threadSafe = false)
            registerPlay("section_blocks_update", ::BlocksS2CP, threadSafe = false)

            registerPlay("chunk_batch_finished", ::ChunkBatchDoneS2CP, threadSafe = false, immediate = true)
            registerPlay("chunk_batch_start", ::ChunkBatchStartS2CP, threadSafe = false, immediate = true)
            registerPlay("chunks_biomes", ::ChunkBiomeS2CP, threadSafe = false, world = true)
            registerPlay("set_chunk_cache_center", ::ChunkCenterS2CP, threadSafe = false)
            registerPlay("light_update", ::ChunkLightS2CP, threadSafe = false, world = true)
            registerPlay("level_chunk_with_light", ::ChunkS2CP, threadSafe = false, world = true)
            registerPlay("set_simulation_distance", ::SimulationDistanceS2CP)
            registerPlay("forget_level_chunk", ::UnloadChunkS2CP, threadSafe = false, world = true)
            registerPlay("set_chunk_cache_radius", ::ViewDistanceS2CP, threadSafe = false)

            registerPlay("set_border_center", ::CenterWorldBorderS2CP, threadSafe = false)
            registerPlay("initialize_border", ::InitializeWorldBorderS2CP, threadSafe = false)
            registerPlay("set_border_lerp_size", ::InterpolateWorldBorderS2CP, threadSafe = false)
            registerPlay("set_border_size", ::SizeWorldBorderS2CP, threadSafe = false)
            registerPlay("set_border_warning_distance", ::WarnBlocksWorldBorderS2CP, threadSafe = false)
            registerPlay("set_border_warning_delay", ::WarnTimeWorldBorderS2CP, threadSafe = false)

            registerPlay("boss_event", BossbarS2CF, threadSafe = false)

            registerPlay("system_chat", ::ChatMessageS2CP, threadSafe = false)
            registerPlay("custom_chat_completions", ::ChatSuggestionsS2CP, threadSafe = false)
            registerPlay("commands", ::CommandsS2CP, threadSafe = false)
            registerPlay("command_suggestions", ::CommandSuggestionsS2CP, threadSafe = false)
            registerPlay("delete_chat", ::HideMessageS2CP, threadSafe = false)
            registerPlay("player_chat", ::SignedChatMessageS2CP, threadSafe = false)
            registerPlay("disguised_chat", ::UnsignedChatMessageS2CP, threadSafe = false)

            registerPlay("player_combat_end", ::EndCombatEventS2CP)
            registerPlay("player_combat_enter", ::EnterCombatEventS2CP)
            registerPlay("player_combat_kill", ::KillCombatEventS2CP)

            registerPlay("container_close", ::CloseContainerS2CP, threadSafe = false)
            registerPlay("container_set_slot", ::ContainerItemS2CP, threadSafe = false)
            registerPlay("container_set_content", ::ContainerItemsS2CP, threadSafe = false)
            registerPlay("container_set_data", ::ContainerPropertiesS2CP, threadSafe = false)
            registerPlay("open_screen", ::OpenContainerS2CP, threadSafe = false)
            registerPlay("mount_screen_open", ::OpenEntityContainerS2CP, threadSafe = false)

            registerPlay("update_mob_effect", ::EntityEffectS2CP, threadSafe = false)
            registerPlay("remove_mob_effect", ::EntityRemoveEffectS2CP, threadSafe = false)
            registerPlay("rotate_head", ::HeadRotationS2CP, threadSafe = false)
            registerPlay("move_entity_pos_rot", ::MovementRotationS2CP, threadSafe = false)
            registerPlay("move_vehicle", ::MoveVehicleS2CP, threadSafe = false)
            registerPlay("player_look_at", ::PlayerFaceS2CP, threadSafe = false)
            registerPlay("player_position", ::PositionRotationS2CP, threadSafe = false)
            registerPlay("player_rotation", ::PlayerRotationS2CP, threadSafe = false)
            registerPlay("move_entity_pos", ::RelativeMoveS2CP, threadSafe = false)
            registerPlay("move_entity_rot", ::RotationS2CP, threadSafe = false)
            registerPlay("teleport_entity", ::TeleportS2CP, threadSafe = false)
            registerPlay("entity_position_sync", ::EntityPositionSyncS2CP, threadSafe = false)
            registerPlay("move_minecart_along_track", ::MoveMinecartAlongTrackS2CP, threadSafe = false)
            registerPlay("projectile_power", ::ProjectilePowerS2CP, threadSafe = false)
            registerPlay("set_cursor_item", ::SetCursorItemS2CP, threadSafe = false)
            registerPlay("set_player_inventory", ::SetPlayerInventoryS2CP, threadSafe = false)
            registerPlay("recipe_book_add", ::RecipeBookAddS2CP, threadSafe = false)
            registerPlay("recipe_book_remove", ::RecipeBookRemoveS2CP, threadSafe = false)
            registerPlay("recipe_book_settings", ::RecipeBookSettingsS2CP, threadSafe = false)
            registerPlay("debug/block_value", ::DebugBlockValueS2CP)
            registerPlay("debug/chunk_value", ::DebugChunkValueS2CP)
            registerPlay("debug/entity_value", ::DebugEntityValueS2CP)
            registerPlay("debug/event", ::DebugEventS2CP)
            registerPlay("debug_sample", ::DebugSampleS2CP)
            registerPlay("add_transient_block", ::AddTransientBlockS2CP)
            registerPlay("game_rule_values", ::GameRuleValuesS2CP)
            registerPlay("game_test_highlight_pos", ::GameTestHighlightPosS2CP)
            registerPlay("low_disk_space_warning", ::LowDiskSpaceWarningS2CP)
            registerPlay("post_effects", ::PostEffectsS2CP, threadSafe = false)
            registerPlay("store_cookie", ::StoreCookieS2CP, threadSafe = false)
            registerPlay("swing_animation", ::SwingAnimationS2CP, threadSafe = false)
            registerPlay("test_instance_block_status", ::TestInstanceBlockStatusS2CP)
            registerPlay("transfer", ::TransferS2CP, threadSafe = false, barrier = true)
            registerPlay("custom_report_details", ::CustomReportDetailsS2CP, threadSafe = false)
            registerPlay("server_links", ::ServerLinksS2CP, threadSafe = false)
            registerPlay("waypoint", ::WaypointS2CP, threadSafe = false)
            registerPlay("clear_dialog", ::ClearDialogS2CP, threadSafe = false)
            registerPlay("show_dialog", ::ShowDialogS2CP, threadSafe = false, extra = PacketExtraHandler.Disconnect)
            registerPlay("set_entity_motion", ::VelocityS2CP, threadSafe = false)

            registerPlay("set_entity_link", ::EntityAttachS2CP, threadSafe = false)
            registerPlay("set_passengers", ::EntityPassengerS2CP, threadSafe = false)

            registerPlay("set_camera", ::CameraS2CP, threadSafe = false)
            registerPlay("set_experience", ::ExperienceS2CP, threadSafe = false)
            registerPlay("set_health", ::HealthS2CP, threadSafe = false)
            registerPlay("set_held_slot", ::HotbarSlotS2CP, threadSafe = false)
            registerPlay("player_abilities", ::PlayerAbilitiesS2CP, threadSafe = false)

            registerPlay("remove_entities", ::EntityDestroyS2CP, threadSafe = false)
            registerPlay("add_experience_orb", ::EntityExperienceOrbS2CP, threadSafe = false)
            registerPlay("add_entity", ::EntityObjectSpawnS2CP, threadSafe = false)
            registerPlay("add_entity_motion", ::AddEntityMotionS2CP, threadSafe = false)

            registerPlay("hurt_animation", ::DamageTiltS2CP, threadSafe = false)
            registerPlay("animate", ::EntityAnimationS2CP, threadSafe = false)
            registerPlay("update_attributes", ::EntityAttributesS2CP, threadSafe = false)
            registerPlay("take_item_entity", ::EntityCollectS2CP, threadSafe = false)
            registerPlay("damage_event", ::EntityDamageS2CP, threadSafe = false)
            registerPlay("set_entity_data", ::EntityDataS2CP, threadSafe = false)
            registerPlay("set_equipment", ::EntityEquipmentS2CP, threadSafe = false)
            registerPlay("entity_event", ::EntityEventS2CP, threadSafe = false)

            registerPlay("open_book", ::BookS2CP, threadSafe = false)
            registerPlay("set_default_spawn_position", ::CompassPositionS2CP)
            registerPlay("place_ghost_recipe", ::CraftingRecipeS2CP, threadSafe = false)
            registerPlay("cooldown", ::ItemCooldownS2CP, threadSafe = false)

            registerPlay("map_item_data", ::MapS2CP, threadSafe = false)

            registerPlay("update_recipes", ::RecipesS2CP, threadSafe = false)
            registerPlay("recipe", ::UnlockRecipesS2CP, threadSafe = false)

            registerPlay("set_objective", ObjectiveS2CF, threadSafe = false)
            registerPlay("set_score", ::PutScoreboardScoreS2CP, threadSafe = false)
            registerPlay("reset_score", ::RemoveScoreboardScoreS2CP, threadSafe = false)
            registerPlay("set_player_team", TeamsS2CF, threadSafe = false)
            registerPlay("set_display_objective", ::ObjectivePositionS2CP, threadSafe = false)

            registerPlay("open_sign_editor", ::SignEditorS2CP, threadSafe = false)

            registerPlay("sound_entity", ::EntitySoundS2CP, threadSafe = false)
            registerPlay("sound", ::SoundEventS2CP, threadSafe = false)
            registerPlay("stop_sound", ::StopSoundS2CP, threadSafe = false)

            registerPlay("player_info_remove", ::TabListRemoveS2CP, threadSafe = false)
            registerPlay("player_info_update", ::TabListS2CP, threadSafe = false)
            registerPlay("tab_list", ::TabListTextS2CP, threadSafe = false)

            registerPlay("ticking_state", ::TickRateS2CP, threadSafe = false)
            registerPlay("ticking_step", ::TickStepS2CP, threadSafe = false)

            registerPlay("clear_titles", ClearTitleS2CF, threadSafe = false)
            registerPlay("set_action_bar_text", ::HotbarTextS2CP, threadSafe = false)
            registerPlay("set_subtitle_text", ::SubtitleS2CP, threadSafe = false)
            registerPlay("set_title_text", ::TitleTextS2CP, threadSafe = false)
            registerPlay("set_titles_animation", ::TitleTimesS2CP, threadSafe = false)

            registerPlay("change_difficulty", ::DifficultyS2CP)
            registerPlay("explode", ::ExplosionS2CP, lowPriority = true)
            registerPlay("level_particles", ::ParticleS2CP)
            registerPlay("set_time", ::TimeS2CP, threadSafe = false)
            registerPlay("merchant_offers", ::VillagerTradesS2CP, threadSafe = false)
            registerPlay("level_event", ::WorldEventS2CP)

            registerPlay("bundle_delimiter", ::BundleS2CP, threadSafe = false)
            registerPlay("game_event", ::GameEventS2CP, threadSafe = false)
            registerPlay("login", ::InitializeS2CP, threadSafe = false, extra = PacketExtraHandler.Disconnect, barrier = true)
            registerPlay("tag_query", ::NbtResponseS2CP)
            registerPlay("server_data", ::PlayStatusS2CP)
            registerPlay("pong_response", { org.libreblock.protocol.packets.s2c.play.PongS2CP(it) })
            registerPlay("start_configuration", ::ReconfigureS2CP, threadSafe = false, barrier = true)
            registerPlay("respawn", ::RespawnS2CP, threadSafe = false, extra = PacketExtraHandler.Disconnect, barrier = true)
            registerPlay("award_stats", ::StatisticsS2CP)

        },
    )

    operator fun get(direction: PacketDirections) = when (direction) {
        PacketDirections.CLIENT_TO_SERVER -> C2S
        PacketDirections.SERVER_TO_CLIENT -> S2C
    }
}
