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

package org.libreblock.data.container.creative

/** The item id renames applied to saved hotbars from data version 3818 on (spec other/gaps-9 statements 18.5, 18.6 and 19). */
object HotbarFixer {
    const val MINIMUM = 3818

    private val STEPS = listOf(
        4541 to mapOf("minecraft:chain" to "minecraft:iron_chain"),
        5012 to mapOf(
            "minecraft:ocean_explorer_map" to "minecraft:ocean_monument_map",
            "minecraft:swamp_explorer_map" to "minecraft:swamp_hut_map",
            "minecraft:trial_explorer_map" to "minecraft:buried_trial_chambers_map",
            "minecraft:woodland_explorer_map" to "minecraft:woodland_mansion_map",
            "minecraft:jungle_explorer_map" to "minecraft:jungle_pyramid_map",
        ),
    )

    /** The renames that apply to a file at [version]; a file at a step's version skips it. */
    fun renames(version: Int): List<Map<String, String>> = STEPS.filter { it.first > version && version <= SavedHotbars.VERSION }.map { it.second }

    /** Upgrades one hotbar (a list of stacks) and the stacks nested in them. */
    fun upgrade(hotbar: Any?, version: Int): Any? {
        val renames = renames(version)
        if (renames.isEmpty()) return hotbar
        return renames.fold(hotbar) { value, rename -> rename(value, rename) }
    }

    private fun rename(value: Any?, renames: Map<String, String>): Any? = when (value) {
        is Map<*, *> -> value.entries.associateTo(LinkedHashMap<String, Any?>()) { (key, entry) ->
            key.toString() to if (key == "id" && entry is String) renames[if (':' in entry) entry else "minecraft:$entry"] ?: entry else rename(entry, renames)
        }
        is List<*> -> value.map { rename(it, renames) }
        else -> value
    }
}
