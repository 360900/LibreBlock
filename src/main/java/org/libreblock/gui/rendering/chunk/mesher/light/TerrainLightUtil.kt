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

package org.libreblock.gui.rendering.chunk.mesher.light

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.identified.Namespaces.minecraft
import java.util.concurrent.ConcurrentHashMap

object TerrainLightUtil {
    const val FULL_SHADE = 0.2f
    const val NO_SHADE = 1.0f
    const val MAX = 240

    private val NO_SHADE_BLOCKS = setOf(
        "barrier", "light", "structure_void", "glass", "tinted_glass",
        "white_stained_glass", "orange_stained_glass", "magenta_stained_glass", "light_blue_stained_glass", "yellow_stained_glass", "lime_stained_glass", "pink_stained_glass", "gray_stained_glass",
        "light_gray_stained_glass", "cyan_stained_glass", "purple_stained_glass", "blue_stained_glass", "brown_stained_glass", "green_stained_glass", "red_stained_glass", "black_stained_glass",
        "copper_grate", "exposed_copper_grate", "weathered_copper_grate", "oxidized_copper_grate",
        "waxed_copper_grate", "waxed_exposed_copper_grate", "waxed_weathered_copper_grate", "waxed_oxidized_copper_grate",
    ).mapTo(HashSet()) { minecraft(it) }
    private val FULL_SHADE_BLOCKS = setOf(minecraft("mud"), minecraft("soul_sand"))
    private val SNOW = minecraft("snow")
    private val SNOW_SHADES = ConcurrentHashMap<BlockState, Float>()
    private val MAGMA = minecraft("magma_block")
    private val SENSORS = setOf(minecraft("sculk_sensor"), minecraft("calibrated_sculk_sensor"))

    fun pack(block: Int, sky: Int) = (block shl 4) or (sky shl 20)
    fun block(packed: Int) = packed and 0xFF
    fun sky(packed: Int) = (packed shr 16) and 0xFF

    fun property(state: BlockState, name: String) = state.properties.entries.firstOrNull { it.key.name == name }?.value?.toString()?.lowercase()

    fun isEmissive(state: BlockState?): Boolean {
        val block = state?.block?.identifier ?: return false
        if (block == MAGMA) return true
        return block in SENSORS && property(state, "sculk_sensor_phase") == "active"
    }

    fun isFullCollision(state: BlockState?): Boolean {
        if (state.isAir()) return false
        return state.stateFlags?.full ?: (BlockStateFlags.FULL_COLLISION in state.flags)
    }

    fun isSolidRender(state: BlockState?): Boolean {
        if (state.isAir()) return false
        return state.stateFlags?.solid ?: (BlockStateFlags.FULL_OPAQUE in state.flags)
    }

    fun blocksLight(state: BlockState?): Boolean {
        if (!isSolidRender(state)) return false
        return (state!!.stateFlags?.damp ?: 15) != 0
    }

    fun shade(state: BlockState?): Float {
        if (state.isAir()) return NO_SHADE
        val block = state.block.identifier
        if (block in NO_SHADE_BLOCKS) return NO_SHADE
        if (block in FULL_SHADE_BLOCKS) return FULL_SHADE
        if (block == SNOW) return SNOW_SHADES.getOrPut(state) { if (property(state, "layers") == "8") FULL_SHADE else NO_SHADE }
        return if (isFullCollision(state)) FULL_SHADE else NO_SHADE
    }

    /** Light of [state] at a position with raw engine light [raw], packed as level * 16 (block in the low byte, sky in the third byte) */
    fun light(state: BlockState?, raw: Int): Int {
        if (isEmissive(state)) return pack(15, 15)
        val block = maxOf(raw and 0x0F, state?.luminance ?: 0)
        return pack(block, (raw shr 4) and 0x0F)
    }

    fun blend(a: Int, b: Int, c: Int, centre: Int): Int {
        var a = a
        var b = b
        var c = c
        if (sky(centre) > 2 * 16 || block(centre) > 2 * 16) {
            a = substitute(a, centre)
            b = substitute(b, centre)
            c = substitute(c, centre)
        }
        return ((a + b + c + centre) shr 2) and 0xFF00FF
    }

    private fun substitute(value: Int, centre: Int): Int {
        if (value == 0) return centre
        if (sky(value) == 0) return value or (centre and 0xFF0000)
        return value
    }

    fun emit(packed: Int, emission: Int): Int {
        if (emission == 0) return packed
        return pack(maxOf(block(packed) / 16, emission), maxOf(sky(packed) / 16, emission))
    }
}
