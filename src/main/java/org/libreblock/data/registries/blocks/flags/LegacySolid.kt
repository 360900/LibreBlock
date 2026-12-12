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

package org.libreblock.data.registries.blocks.flags

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape

/** The legacy solid flag of a block state, see spec `fluid/client-rendering` rule 13 and `item/use-gaps` statements 27 to 30. */
object LegacySolid {
    private val WOODS = listOf("oak", "spruce", "birch", "acacia", "cherry", "jungle", "dark_oak", "pale_oak", "crimson", "warped", "mangrove", "bamboo", "poplar")
    private val COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
    private val COPPER = listOf("", "exposed_", "weathered_", "oxidized_").let { it + it.map { "waxed_$it" } }
    private val CORALS = listOf("tube", "brain", "bubble", "fire", "horn")

    val FORCED_ON: Set<String> = buildSet {
        addAll(listOf("cobweb", "moving_piston", "oak_fence", "cake", "candle_cake", "iron_chain", "shulker_box", "turtle_egg", "dried_ghast", "conduit", "bamboo_sapling", "bamboo", "bell", "lantern", "soul_lantern"))
        addAll(listOf("amethyst_cluster", "large_amethyst_bud", "medium_amethyst_bud", "small_amethyst_bud", "sculk_vein", "icicle", "pointed_dripstone", "sulfur_spike"))
        addAll(listOf("stone_pressure_plate", "polished_blackstone_pressure_plate", "light_weighted_pressure_plate", "heavy_weighted_pressure_plate"))
        for (wood in WOODS) for (suffix in listOf("sign", "wall_sign", "hanging_sign", "wall_hanging_sign", "pressure_plate", "fence_gate")) add("${wood}_$suffix")
        for (color in COLORS) for (suffix in listOf("candle_cake", "banner", "wall_banner", "shulker_box")) add("${color}_$suffix")
        for (copper in COPPER) for (suffix in listOf("copper_chain", "copper_lantern", "lightning_rod")) add(copper + suffix)
        for (coral in CORALS) for (suffix in listOf("coral_block", "coral", "coral_fan", "coral_wall_fan")) add("dead_${coral}_$suffix")
    }
    val FORCED_OFF = setOf("ladder", "snow", "end_rod", "chorus_plant", "chorus_flower", "azalea", "flowering_azalea", "big_dripleaf")
    val DYNAMIC = setOf("scaffolding", "powder_snow")

    private const val MEAN_EDGE = 0.7291666666666666

    fun forced(block: ResourceLocation): Boolean? {
        if (block.namespace != "minecraft") return null
        val path = block.path
        if (path in FORCED_ON || path.endsWith("_wall")) return true
        if (path in FORCED_OFF || path in DYNAMIC) return false
        return null
    }

    fun of(block: ResourceLocation, collision: Shape?): Boolean {
        forced(block)?.let { return it }
        val boxes = when (collision) {
            is AABB -> listOf(collision)
            is AABBList -> collision.aabbs.toList()
            else -> emptyList()
        }
        if (boxes.isEmpty()) return false
        val x = boxes.maxOf { it.max.x } - boxes.minOf { it.min.x }
        val y = boxes.maxOf { it.max.y } - boxes.minOf { it.min.y }
        val z = boxes.maxOf { it.max.z } - boxes.minOf { it.min.z }
        if ((x + y + z) / 3.0 >= MEAN_EDGE) return true
        return y >= 1.0
    }
}
