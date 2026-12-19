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

object ControlsProfileMigration {
    private val STICKY_DEBUG_TOGGLE = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("action" to mapOf("STICKY" to listOf("KEY_F3"))))
    private val RELEASE_SPECTATOR_EFFECTS = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("action" to mapOf("RELEASE" to listOf("KEY_F4"))))

    /**
     * The debug overlay toggle moved from pressing F3 (sticky) to releasing it; drop the stored old default
     */
    fun migrate1(data: ObjectNode) {
        val bindings = data["bindings"]?.nullCast<ObjectNode>() ?: return
        if (bindings["libreblock:toggle_debug_hud"] != STICKY_DEBUG_TOGGLE) return
        bindings.remove("libreblock:toggle_debug_hud")
    }

    /**
     * Mouse sensitivity changed from a multiplier (default 1) to the 0 to 1 option (default 0.5, ui/options-video); drop the stored old value
     */
    fun migrate2(data: ObjectNode) {
        data["mouse"]?.nullCast<ObjectNode>()?.remove("sensitivity")
    }

    /**
     * The spectator effect toggle moved from releasing F4 to pressing it; drop the stored old default
     */
    fun migrate3(data: ObjectNode) {
        val bindings = data["bindings"]?.nullCast<ObjectNode>() ?: return
        if (bindings["libreblock:toggle_spectator_shader_effects"] != RELEASE_SPECTATOR_EFFECTS) return
        bindings.remove("libreblock:toggle_spectator_shader_effects")
    }
}
