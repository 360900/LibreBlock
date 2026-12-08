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

package org.libreblock.data.registries.blocks.types.pixlyzer.water

import org.libreblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidFilled
import org.libreblock.data.registries.blocks.types.pixlyzer.PixLyzerBlock
import org.libreblock.data.registries.factory.clazz.MultiClassFactory
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries

open class SeagrassBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : PixLyzerBlock(identifier, registries, data), FluidFilled {
    override val fluid: Fluid = registries.fluid[WaterFluid]!!

    override val lightProperties get() = FluidBlock.LIGHT_PROPERTIES

    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT


    companion object : PixLyzerBlockFactory<SeagrassBlock>, MultiClassFactory<SeagrassBlock> {
        override val ALIASES: Set<String> = setOf("TallSeagrassBlock")

        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): SeagrassBlock {
            return SeagrassBlock(identifier, registries, data)
        }
    }
}
