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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.atlas.GuiAtlasSprites
import org.libreblock.gui.rendering.textures.atlas.MissingTexture

/** GUI sprites of the 26.4 HUD (spec ui/hud, Data and identifiers), keyed by sprite id path. */
object HudSprites {
    val ATLAS = libreblock("hud/sprites")
    private const val MISSING = "missingno"

    private val SPRITES: Map<String, Pair<Int, Int>> = buildMap {
        put("hud/hotbar", Pair(182, 22))
        put("hud/hotbar_selection", Pair(24, 23))
        put("hud/hotbar_offhand_left", Pair(29, 24))
        put("hud/hotbar_offhand_right", Pair(29, 24))
        put("hud/hotbar_attack_indicator_background", Pair(18, 18))
        put("hud/hotbar_attack_indicator_progress", Pair(18, 18))
        put("hud/crosshair", Pair(15, 15))
        put("hud/crosshair_attack_indicator_full", Pair(16, 16))
        put("hud/crosshair_attack_indicator_background", Pair(16, 4))
        put("hud/crosshair_attack_indicator_progress", Pair(16, 4))
        for (name in listOf("armor_empty", "armor_half", "armor_full", "food_empty", "food_half", "food_full", "food_empty_hunger", "food_half_hunger", "food_full_hunger", "air", "air_bursting", "air_empty")) {
            put("hud/$name", Pair(9, 9))
        }
        for (type in listOf("", "poisoned_", "withered_", "absorbing_", "frozen_")) {
            for (hardcore in listOf("", "hardcore_")) {
                for (fill in listOf("full", "half")) {
                    for (blinking in listOf("", "_blinking")) put("hud/heart/$type$hardcore$fill$blinking", Pair(9, 9))
                }
            }
        }
        for (name in listOf("container", "container_blinking", "container_hardcore", "container_hardcore_blinking", "vehicle_container", "vehicle_full", "vehicle_half")) {
            put("hud/heart/$name", Pair(9, 9))
        }
        for (name in listOf("experience_bar_background", "experience_bar_progress", "locator_bar_background", "jump_bar_background", "jump_bar_cooldown", "jump_bar_progress")) {
            put("hud/$name", Pair(182, 5))
        }
        put("hud/locator_bar_arrow_up", Pair(7, 5))
        put("hud/locator_bar_arrow_down", Pair(7, 5))
        for (name in listOf("default_0", "default_1", "default_2", "default_3", "bowtie")) {
            put("hud/locator_bar_dot/$name", Pair(9, 9))
        }
        for (color in listOf("pink", "blue", "red", "green", "yellow", "purple", "white", "notched_6", "notched_10", "notched_12", "notched_20")) {
            put("boss_bar/${color}_background", Pair(182, 5))
            put("boss_bar/${color}_progress", Pair(182, 5))
        }
        for (name in listOf("ping_unknown", "ping_1", "ping_2", "ping_3", "ping_4", "ping_5")) {
            put("icon/$name", Pair(10, 8))
        }
        put("icon/chat_modified", Pair(9, 9))
        put("hud/effect_background", Pair(24, 24))
        put("hud/effect_background_ambient", Pair(24, 24))
        put("friends/profile", Pair(24, 24))
        put("friends/profile_highlighted", Pair(24, 24))
        for (name in listOf("teleport_to_player", "teleport_to_team", "scroll_left", "scroll_right", "close")) {
            put("spectator/$name", Pair(16, 16))
        }
    }

    private fun element(texture: String, width: Int, height: Int): JsonObject = mapOf("0" to mapOf("texture" to texture, "resolution" to listOf(width, height)))

    fun register(atlas: AtlasManager) {
        val data: MutableMap<String, Any> = HashMap()
        for ((path, size) in SPRITES) {
            data[path] = element("minecraft:gui/sprites/$path", size.first, size.second)
        }
        data[MISSING] = element(MissingTexture.ID.toString(), MissingTexture.SIZE, MissingTexture.SIZE)
        atlas.load(ATLAS, data)
    }

    /** The sprite [path], or the missing sprite when the atlas does not contain it (rendering/textures rule 41). */
    operator fun get(gui: GUIRenderer, path: String): AtlasElement? {
        GuiAtlasSprites[gui, ResourceLocation.of(path), SPRITES[path]?.let { Vec2i(it.first, it.second) }]?.takeIf { it.texture.uploaded }?.let { return it }
        return gui.atlas.getOrNull(ATLAS)?.let { it[path] ?: it[MISSING] }
    }
}
