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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.registries.blocks.flags.FaceShape
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags

/** Light properties of a cell's state, spec `light/engine` section 1; `null` is air, [UNLOADED] a cell of a chunk that is not loaded (bedrock). */
object LightRules {
    val UNLOADED = Any()
    const val DOWN = 0

    fun damp(state: Any?): Int = when (state) {
        null -> 0
        is BlockState -> state.stateFlags?.damp ?: if (BlockStateFlags.FULL_OPAQUE in state.flags) 15 else 0
        else -> 15
    }

    fun cost(state: Any?) = maxOf(1, damp(state))

    fun emission(state: Any?) = (state as? BlockState)?.luminance ?: 0

    private fun lightShape(state: Any?) = (state as? BlockState)?.stateFlags?.lightShape == true

    /** Face shapes used for light, `null` for a shapeless state. */
    fun faces(state: Any?): Array<FaceShape>? {
        val flags = (state as? BlockState)?.stateFlags ?: return null
        if (!flags.lightShape || flags.occlusion == null) return null
        return flags.faces
    }

    fun shapeless(state: Any?) = faces(state) == null

    /** Whether light moving from [from] into the neighbour [to] in [direction] is blocked by their faces. */
    fun blocked(from: Any?, to: Any?, direction: Int): Boolean {
        val a = faces(from)?.get(direction) ?: FaceShape.EMPTY
        val b = faces(to)?.get(direction xor 1) ?: FaceShape.EMPTY
        return a.fullWith(b)
    }

    /** Sky light column edge between [upper] and the state [lower] right below it. */
    fun occluded(upper: Any?, lower: Any?) = damp(lower) != 0 || blocked(upper, lower, DOWN)

    fun triggersUpdate(previous: BlockState?, next: BlockState?): Boolean {
        return damp(previous) != damp(next) || emission(previous) != emission(next) || lightShape(previous) || lightShape(next)
    }
}
