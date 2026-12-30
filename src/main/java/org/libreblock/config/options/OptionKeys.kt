/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.options

import org.libreblock.config.key.InputKey
import org.libreblock.config.key.InputKey.Companion.toCode
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation

/** The options file binding lines (`key_<id>`) and the client bindings they set (ui/controls, Data and identifiers). */
object OptionKeys {
    val BINDINGS: Map<String, ResourceLocation> = linkedMapOf(
        "key.attack" to "attack", "key.use" to "use_item", "key.forward" to "move_forward", "key.left" to "move_left", "key.back" to "move_backwards", "key.right" to "move_right",
        "key.jump" to "move_jump", "key.sneak" to "move_sneak", "key.sprint" to "move_sprint", "key.drop" to "drop_item", "key.inventory" to "local_inventory", "key.chat" to "open_chat",
        "key.playerlist" to "enable_tab_list", "key.pickItem" to "pick_item", "key.spectatorHotbar" to "spectator_hotbar", "key.command" to "open_command_chat", "key.friends" to "friends", "key.otherPlayers" to "social_interactions", "key.toggleGui" to "enable_hud",
        "key.toggleSpectatorShaderEffects" to "toggle_spectator_shader_effects", "key.screenshot" to "take_screenshot", "key.togglePerspective" to "camera_third_person", "key.smoothCamera" to "smooth_camera",
        "key.fullscreen" to "toggle_fullscreen", "key.spectatorOutlines" to "spectator_outlines", "key.swapOffhand" to "swap_items", "key.repeatRecipeOrTrade" to "repeat_recipe_or_trade", "key.saveToolbarActivator" to "save_toolbar_activator", "key.loadToolbarActivator" to "load_toolbar_activator",
        "key.advancements" to "advancements", "key.quickActions" to "quick_actions", "key.debug.overlay" to "toggle_debug_hud", "key.debug.modifier" to "debug_modifier",
        "key.debug.reloadChunk" to "clear_chunk_cache", "key.debug.showHitboxes" to "toggle_hitboxes", "key.debug.clearChat" to "debug_clear_chat", "key.debug.crash" to "debug_crash", "key.debug.showChunkBorders" to "toggle_chunk_borders",
        "key.debug.showAdvancedTooltips" to "debug_advanced_tooltips", "key.debug.copyRecreateCommand" to "debug_inspect", "key.debug.spectate" to "debug_spectate", "key.debug.switchGameMode" to "debug_gamemode_switcher",
        "key.debug.debugOptions" to "debug_options", "key.debug.focusPause" to "debug_focus_pause", "key.debug.dumpDynamicTextures" to "debug_dump_textures", "key.debug.reloadResourcePacks" to "debug_reload_resources",
        "key.debug.profiling" to "debug_profiling", "key.debug.copyLocation" to "debug_copy_location", "key.debug.dumpVersion" to "debug_version", "key.debug.profilingChart" to "debug_chart_profiler",
        "key.debug.fpsCharts" to "debug_chart_fps", "key.debug.networkCharts" to "debug_chart_network", "key.debug.lightmapTexture" to "debug_lightmap", "key.debug.improvedTransparency" to "debug_oit",
        "key.debug.environmentAttributeOptions" to "debug_environment_attributes",
    ).mapValues { libreblock(it.value) } + (1..9).associate { "key.hotbar.$it" to libreblock("hotbar_slot_$it") } + ("key.zoom" to libreblock("zoom"))

    private val IDS = BINDINGS.entries.associate { (id, name) -> name to id }

    fun id(name: ResourceLocation) = IDS[name]

    fun matches(profile: ControlsProfile, id: String, key: KeyCodes): Boolean {
        val name = BINDINGS[id] ?: return false
        val binding = profile.bindings[name]
        if (binding == null) {
            val default = GameOptions.KEYS.firstOrNull { it.first == id }?.second ?: return false
            return InputKey.parse(default).toCode() == key
        }
        return binding.action.values.any { key in it }
    }

    /** The saved name of the key that triggers [binding] (its first key outside the modifiers), the unbound key when it has none. */
    fun name(binding: KeyBinding): String {
        val code = binding.action.entries.firstOrNull { it.key != KeyActions.MODIFIER }?.value?.firstOrNull() ?: return InputKey.UNKNOWN.name
        return InputKey.of(code).name
    }

    /** The key that [rebind] to the saved key [name] leaves a binding on: the unbound key when the client can not tell [name] apart. */
    fun effective(name: String): String = InputKey.of(InputKey.parse(name).toCode() ?: return InputKey.UNKNOWN.name).name

    /** Sets the trigger key of [binding] to the saved key [name], keeping its modifiers; returns whether it changed. */
    fun rebind(binding: KeyBinding, name: String): Boolean {
        if (name(binding) == name) return false
        val code = InputKey.parse(name).toCode()
        val action = binding.action.keys.firstOrNull { it != KeyActions.MODIFIER } ?: KeyActions.PRESS
        binding.action[action] = if (code == null) linkedSetOf() else linkedSetOf(code)
        return true
    }
}
