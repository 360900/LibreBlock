/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.config.profile.profiles.controls

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.util.json.Jackson
import kotlin.math.cbrt

object ControlsProfileMigration {
    private val STICKY_DEBUG_TOGGLE = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("action" to mapOf("STICKY" to listOf("KEY_F3"))))
    private val RELEASE_SPECTATOR_EFFECTS = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("action" to mapOf("RELEASE" to listOf("KEY_F4"))))
    private val SHIFT_STOP_SPECTATING = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("action" to mapOf("PRESS" to listOf("KEY_LEFT_SHIFT"))))
    private val SHIFT_CHORDS = mapOf("libreblock:debug_smart_culling" to "KEY_L", "libreblock:debug_chunk_section_visibility" to "KEY_V")
        .mapValues { (_, key) -> Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("action" to mapOf("MODIFIER" to listOf("KEY_F3", "KEY_LEFT_SHIFT"), "PRESS" to listOf(key)))) }

    private val RENAMED = mapOf(
        "open_command" to "open_command_chat", "switch_fun_effects" to "switch_fun_settings", "chunk_border" to "toggle_chunk_borders",
        "pause_incoming" to "network_pause_incoming", "pause_outgoing" to "network_pause_outgoing",
    )
    /** The modifier and the action of the debug keys the first menu had. */
    private val CHORDS = listOf("debug_polygon", "network_pause_incoming", "network_pause_outgoing", "camera_debug_view", "fullbright").associateWith { "KEY_F4" to "STICKY" } +
        listOf("cursor_mode", "switch_fun_settings").associateWith { "KEY_F4" to "PRESS" } +
        listOf("toggle_hitboxes", "toggle_chunk_borders", "clear_chunk_cache", "debug_clear_chat", "debug_copy_location", "debug_spectate", "debug_focus_pause").associateWith { "KEY_F3" to "PRESS" }
    /** Stored old defaults of keys that work in another way today, or are gone. */
    private val OLD_DEFAULTS = mapOf(
        "toggle_hitboxes" to mapOf("MODIFIER" to "KEY_F3", "STICKY" to "KEY_B"), "toggle_chunk_borders" to mapOf("MODIFIER" to "KEY_F3", "STICKY" to "KEY_G"),
        "toggle_debug_hud" to mapOf("RELEASE" to "KEY_F3"), "back" to mapOf("RELEASE" to "KEY_ESCAPE"), "enable_debug_hud" to mapOf("STICKY" to "KEY_F3"), "recalculate_light" to mapOf("MODIFIER" to "KEY_F4", "PRESS" to "KEY_A"),
        "drop_item_stack" to mapOf("PRESS" to "KEY_Q", "MODIFIER" to "KEY_LEFT_CONTROL"), "move_change_fly" to mapOf("DOUBLE_PRESS" to "KEY_SPACE"), "move_start_elytra_fly" to mapOf("PRESS" to "KEY_SPACE"),
        "debug_options" to mapOf("MODIFIER" to "KEY_F3", "PRESS" to "KEY_F6"), // worked in every screen
    ).mapValues { (_, action) -> Jackson.MAPPER.valueToTree<ObjectNode>(action.mapValues { (_, key) -> listOf(key) }) }

    /**
     * The debug overlay toggle moved from pressing F3 (sticky) to releasing it; drop the stored old default
     */
    fun migrate1(data: ObjectNode) {
        val bindings = data["bindings"]?.nullCast<ObjectNode>() ?: return
        if (bindings["libreblock:toggle_debug_hud"] != STICKY_DEBUG_TOGGLE) return
        bindings.remove("libreblock:toggle_debug_hud")
    }

    /**
     * Mouse sensitivity changed from a multiplier (default 1) to the 0 to 1 option (default 0.5, ui/options-video), whose cube turns the camera: a changed one keeps its speed.
     * Scroll sensitivity was the distance to scroll for one slot, where less than a notch of the wheel changed nothing, and is a multiplier now.
     */
    fun migrate2(data: ObjectNode) {
        val mouse = data["mouse"]?.nullCast<ObjectNode>() ?: return
        mouse.remove("sensitivity")?.takeIf { it.isNumber }?.asDouble()?.let { if (it != 1.0) mouse.put("sensitivity", ((cbrt(it.coerceAtLeast(0.0) / 12.0) - 0.2) / 0.6).coerceIn(0.0, 1.0)) }
        mouse.remove("scroll_sensitivity")?.takeIf { it.isNumber }?.asDouble()?.let { if (it > 1.0) mouse.put("scroll_sensitivity", (1.0 / it).coerceAtLeast(0.01)) }
    }

    /**
     * The first key menu used names for some keys that nothing listened to, and put the new key of a debug combination where its modifier belongs.
     * Every old default was stored as well, once a world was open.
     */
    private fun oldMenu(bindings: ObjectNode) {
        for ((name, old) in OLD_DEFAULTS) if (bindings["libreblock:$name"]?.get("action") == old) bindings.remove("libreblock:$name")
        for ((old, name) in RENAMED) {
            val action = bindings.remove("libreblock:$old")?.get("action") ?: continue
            (bindings["libreblock:$name"]?.nullCast<ObjectNode>() ?: bindings.putObject("libreblock:$name")).replace("action", action)
        }
        for ((name, chord) in CHORDS) {
            val action = bindings["libreblock:$name"]?.get("action")?.nullCast<ObjectNode>()?.takeIf { it.size() == 1 } ?: continue
            val keys = action.remove("MODIFIER") ?: continue
            action.putArray("MODIFIER").add(chord.first)
            action.replace(chord.second, keys)
        }
    }

    /**
     * The spectator effect toggle moved from releasing F4 to pressing it; drop the stored old default
     */
    fun migrate3(data: ObjectNode) {
        val bindings = data["bindings"]?.nullCast<ObjectNode>() ?: return
        oldMenu(bindings)
        if (bindings["libreblock:toggle_spectator_shader_effects"] != RELEASE_SPECTATOR_EFFECTS) return
        bindings.remove("libreblock:toggle_spectator_shader_effects")
    }

    /**
     * The smart culling and section visibility chords moved from F3 + Shift + L and V to F3 + K and J; drop the stored old defaults
     */
    fun migrate4(data: ObjectNode) {
        val bindings = data["bindings"]?.nullCast<ObjectNode>() ?: return
        for ((name, old) in SHIFT_CHORDS) if (bindings[name] == old) bindings.remove(name)
    }

    /**
     * Stopping to spectate has no key of its own any more, as the server ends it on sneaking; drop the stored old default
     */
    fun migrate5(data: ObjectNode) {
        val bindings = data["bindings"]?.nullCast<ObjectNode>() ?: return
        if (bindings["libreblock:stop_spectating"] != SHIFT_STOP_SPECTATING) return
        bindings.remove("libreblock:stop_spectating")
    }
}
