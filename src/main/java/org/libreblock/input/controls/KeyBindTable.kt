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

package org.libreblock.input.controls

import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.KeyNames

/** The bindings of the key binds screen with their categories and sort order (ui/controls statements 12, 75 and 77, Data, binding table). */
object KeyBindTable {

    enum class Category {
        MOVEMENT, MISC, MULTIPLAYER, GAMEPLAY, INVENTORY, CREATIVE, SPECTATOR, DEBUG;

        val translationKey = "key.category.minecraft.${name.lowercase()}"
    }

    class Entry(val id: String, val default: String, val category: Category, val order: Int)

    private val CATEGORIES = mapOf(
        Category.GAMEPLAY to setOf("key.attack", "key.use", "key.pickItem"),
        Category.MOVEMENT to setOf("key.forward", "key.left", "key.back", "key.right", "key.jump", "key.sneak", "key.sprint"),
        Category.INVENTORY to setOf("key.drop", "key.inventory", "key.swapOffhand", "key.repeatRecipeOrTrade") + (1..9).map { "key.hotbar.$it" },
        Category.MULTIPLAYER to setOf("key.chat", "key.playerlist", "key.command", "key.friends", "key.otherPlayers"),
        Category.MISC to setOf("key.toggleGui", "key.toggleSpectatorShaderEffects", "key.screenshot", "key.togglePerspective", "key.smoothCamera", "key.zoom", "key.fullscreen", "key.advancements", "key.quickActions"),
        Category.SPECTATOR to setOf("key.spectatorOutlines", "key.spectatorHotbar"),
        Category.CREATIVE to setOf("key.saveToolbarActivator", "key.loadToolbarActivator"),
    )
    private val ORDERS = mapOf("key.debug.overlay" to -2, "key.debug.modifier" to -1, "key.debug.profilingChart" to 1, "key.debug.fpsCharts" to 2, "key.debug.networkCharts" to 3, "key.debug.lightmapTexture" to 4, "key.debug.environmentAttributeOptions" to 5)

    /** In options-file (registration) order. */
    val ENTRIES = GameOptions.KEYS.map { (id, default) -> Entry(id, default, CATEGORIES.entries.find { id in it.value }?.key ?: Category.DEBUG, ORDERS[id] ?: 0) }

    /** Category order, then sort order, then translated name in code-unit order (statement 75). */
    fun sorted(name: (String) -> String): List<Entry> = ENTRIES.sortedWith(compareBy<Entry>({ it.category.ordinal }, { it.order }).thenBy { name(it.id) })

    /** For each conflicting binding, the other bindings on its key in options-file order (statement 77); [keys] maps ids to saved key names. */
    fun conflicts(keys: Map<String, String>): Map<String, List<String>> = KeyConflicts.find(ENTRIES.map {
        val key = keys[it.id] ?: it.default
        KeyConflicts.Entry(it.id, key, key != KeyNames.UNKNOWN, key == it.default)
    })
}
