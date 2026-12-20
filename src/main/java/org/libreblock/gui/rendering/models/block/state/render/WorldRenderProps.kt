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

package org.libreblock.gui.rendering.models.block.state.render

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLighting
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.tags.TagManager
import java.util.*

class WorldRenderProps(
    val offset: Vec3f,
    val mesh: BlockVertexConsumer,
    val random: Random?,
    val neighbours: Array<BlockState?>,
    val light: ByteArray,
    val details: IntInlineSet,
    val lighting: TerrainLighting,
    var cutoutLeaves: Boolean = true,
    val tags: TagManager? = null,
) {
    val lightBuffer = IntArray(4)
    val brightnessBuffer = IntArray(4)
    private var visible = 0
    private var tested = 0

    /** Set when the meshed block is a leaves block and cutout leaves are off: everything goes to the solid layer */
    var solid = false

    fun reset() {
        tested = 0
        visible = 0
    }

    fun transparency(transparency: TextureTransparencies) = if (solid) TextureTransparencies.OPAQUE else transparency

    /** The face test of [direction] for the meshed [state], evaluated once per block */
    fun isVisible(state: BlockState, direction: Int): Boolean {
        val mask = 1 shl direction
        if (tested and mask != 0) return visible and mask != 0
        tested = tested or mask
        if (!test(state, Directions.VALUES[direction])) return false
        visible = visible or mask
        return true
    }

    private fun test(state: BlockState, direction: Directions): Boolean {
        val neighbour = neighbours[direction.ordinal] ?: return true
        if (neighbour.isAir()) return true
        val flags = state.stateFlags
        val neighbourFlags = neighbour.stateFlags
        if (flags != null && neighbourFlags != null) return !StateFlags.canCull(flags, neighbourFlags, direction, cutoutLeaves, tags)
        return BlockStateFlags.FULL_OPAQUE !in neighbour.flags
    }
}
