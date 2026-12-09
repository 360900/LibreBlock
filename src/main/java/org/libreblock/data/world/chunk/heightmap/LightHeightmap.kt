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

package org.libreblock.data.world.chunk.heightmap

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.gui.rendering.util.VecUtil.sectionHeight

class LightHeightmap(chunk: Chunk) : ChunkHeightmap(chunk) {


    override fun recalculate() {
        super.recalculate()
        chunk.light.sky.calculate()
    }

    override fun onHeightmapUpdate(x: Int, z: Int, previousY: Int, y: Int) {
        if (previousY > y) {
            // block is lower
            return chunk.light.sky.floodFill(x, z)
        }
        // block is now higher
        // ToDo: Neighbours
        val sections = chunk.sections

        chunk.light.bottom.reset()
        for (height in previousY.sectionHeight downTo y.sectionHeight) {
            sections[height]?.light?.reset()
        }
        for (height in previousY.sectionHeight downTo y.sectionHeight) {
            sections[height]?.light?.calculate()
        }
        chunk.light.sky.calculate()
    }


    override fun passes(state: BlockState): HeightmapPass {
        val light = state.block.getLightProperties(state)
        if (!light.skylightEnters) return HeightmapPass.ABOVE

        val flags = state.stateFlags
        if (flags != null && flags.lightShape) {
            if (flags.face(Directions.UP.ordinal).isFull) return HeightmapPass.ABOVE
            if (flags.face(Directions.DOWN.ordinal).isFull) return HeightmapPass.IN
        }

        if (light.filtersSkylight) return HeightmapPass.IN
        if (!light.propagatesLight(Directions.DOWN)) return HeightmapPass.IN


        return HeightmapPass.PASSES
    }
}
