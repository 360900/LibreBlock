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

package org.libreblock.data.registries.item.behavior

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The waxing table and the block reactions in front of honeycomb and shears: item/use-gaps statements 19 to 26. */
object HoneycombBehavior {
    private val AGES = listOf("", "exposed_", "weathered_", "oxidized_")
    private val FAMILIES = listOf(
        "cut_copper", "cut_copper_slab", "cut_copper_stairs", "chiseled_copper", "copper_door", "copper_trapdoor", "copper_bars", "copper_grate",
        "copper_bulb", "copper_chest", "copper_golem_statue", "lightning_rod", "copper_lantern", "copper_chain",
    )
    private val COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")

    /** The 60 unwaxed ids of the waxing table (statement 19). */
    val WAXABLE: Set<ResourceLocation> = (listOf("copper_block", "exposed_copper", "weathered_copper", "oxidized_copper") + FAMILIES.flatMap { family -> AGES.map { it + family } }).map { minecraft(it) }.toSet()

    private fun unwaxed(family: String) = AGES.map { minecraft(it + family) }.toSet()

    val COPPER_CHESTS = unwaxed("copper_chest")
    val COPPER_GOLEM_STATUES = unwaxed("copper_golem_statue")
    val WAXED_COPPER_GOLEM_STATUES = COPPER_GOLEM_STATUES.map { waxed(it) }.toSet()

    /** Statement 23.1: the unwaxed copper doors, trapdoors and chests, whose reaction falls to the empty-hand path. */
    val OPENABLE = unwaxed("copper_door") + unwaxed("copper_trapdoor") + COPPER_CHESTS

    /** Statement 23.4: the sign applicators, by item id. */
    val SIGN_APPLICATORS = (listOf("honeycomb", "ink_sac", "glow_ink_sac") + COLORS.map { "${it}_dye" }).map { minecraft(it) }.toSet()

    /** Statement 24: the growing plant heads, whose `age` runs to [MAX_AGE]. */
    val PLANT_HEADS = setOf("kelp", "weeping_vines", "twisting_vines", "cave_vines").map { minecraft(it) }.toSet()
    const val MAX_AGE = 25

    fun waxed(id: ResourceLocation) = ResourceLocation(id.namespace, "waxed_" + id.path)
}
