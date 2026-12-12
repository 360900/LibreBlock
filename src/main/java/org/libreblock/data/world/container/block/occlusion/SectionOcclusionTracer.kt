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

package org.libreblock.data.world.container.block.occlusion

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.block.BlockSectionDataProvider

object SectionOcclusionTracer {
    fun calculateFast(provider: BlockSectionDataProvider): BooleanArray? {
        if (provider.fullOpaqueCount < FaceVisibility.OPEN_THRESHOLD) {
            return SectionOcclusion.NOT_OCCLUDED
        }
        if (provider.fullOpaqueCount >= ChunkSize.BLOCKS_PER_SECTION) {
            return SectionOcclusion.ALL_OCCLUDED
        }

        val min = provider.minPosition
        val max = provider.maxPosition
        if (min.x > 0 && min.y > 0 && min.z > 0 && max.x < ChunkSize.SECTION_MAX_X && max.y < ChunkSize.SECTION_MAX_Y && max.z < ChunkSize.SECTION_MAX_Z) {
            return SectionOcclusion.NOT_OCCLUDED
        }

        return null
    }

    fun calculateVisibility(provider: BlockSectionDataProvider): FaceVisibility {
        if (provider.fullOpaqueCount < FaceVisibility.OPEN_THRESHOLD) return FaceVisibility.ALL
        if (provider.fullOpaqueCount >= ChunkSize.BLOCKS_PER_SECTION) return FaceVisibility.NONE
        val min = provider.minPosition
        val max = provider.maxPosition
        if (min.x > 0 && min.y > 0 && min.z > 0 && max.x < ChunkSize.SECTION_MAX_X && max.y < ChunkSize.SECTION_MAX_Y && max.z < ChunkSize.SECTION_MAX_Z) {
            return FaceVisibility.ALL
        }
        return FaceVisibility.compute(provider.fullOpaque, provider.fullOpaqueCount)
    }

    fun calculate(provider: BlockSectionDataProvider): BooleanArray {
        return calculateVisibility(provider).toPairOcclusion()
    }

    inline fun BlockState?.isFullyOpaque(): Boolean {
        if (this == null) return false
        return BlockStateFlags.FULL_OPAQUE in flags
    }
}
