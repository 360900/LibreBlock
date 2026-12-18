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

package org.libreblock.data.registries.fluid

import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.fluid.fluids.EmptyFluid
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid

/** Fluid states of block states, see spec `fluid/client-rendering` rules 1 and 2. */
object FluidStates {

    val BlockState?.fluidContent: FluidContent
        get() {
            if (this == null) return FluidContent.EMPTY
            stateFlags?.let { return it.fluid }
            if (BlockStateFlags.WATERLOGGED in flags) return FluidContent.WATER_SOURCE
            val block = block as? FluidHolder ?: return FluidContent.EMPTY
            val fluid = block.fluid
            val kind = fluid.kind
            if (kind == FluidKind.NONE) return FluidContent.EMPTY
            val id = if (kind == FluidKind.OTHER) fluid.identifier else null
            if (block !is FluidBlock) return FluidContent(kind, true, 8, false, id)
            val level = this[FluidBlock.LEVEL]
            return when {
                level == 0 -> FluidContent(kind, true, 8, false, id)
                level < 8 -> FluidContent(kind, false, 8 - level, false, id)
                else -> FluidContent(kind, false, 8, true, id)
            }
        }

    val FluidContent.height: Float get() = if (empty) 0.0f else level / 9.0f

    val BlockState?.fluidKind: FluidKind get() = fluidContent.kind

    val Fluid.kind: FluidKind
        get() = when (this) {
            is WaterFluid -> FluidKind.WATER
            is LavaFluid -> FluidKind.LAVA
            is EmptyFluid -> FluidKind.NONE
            else -> FluidKind.OTHER
        }
}
