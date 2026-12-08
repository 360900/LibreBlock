/*
 * OpenBlock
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

package org.openblock.data.registries.blocks.types.pixlyzer.plant

import org.openblock.camera.target.targets.BlockTarget
import org.openblock.data.registries.blocks.MinecraftBlocks
import org.openblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.blocks.state.BlockStateFlags
import org.openblock.data.registries.blocks.wawla.BlockWawlaProvider
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.registries.Registries
import org.openblock.data.text.BaseComponent
import org.openblock.data.text.ChatComponent
import org.openblock.data.text.TextComponent
import org.openblock.data.text.formatting.color.ChatColors
import org.openblock.protocol.network.session.play.PlaySession

open class CropBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : PlantBlock(identifier, registries, data), BlockWawlaProvider {

    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT

    override fun canPlaceOn(blockState: BlockState): Boolean {
        return blockState.block.identifier == MinecraftBlocks.FARMLAND
    }

    override fun getWawlaInformation(session: PlaySession, target: BlockTarget): ChatComponent {
        val light = session.world.getLight(target.blockPosition)

        val component = BaseComponent("Light: ")

        component += TextComponent(light.block).color(if (light.block < MIN_LIGHT_LEVEL) ChatColors.RED else ChatColors.GREEN)

        component += " (${light.sky})"

        return component
    }

    companion object : PixLyzerBlockFactory<CropBlock> {
        const val MIN_LIGHT_LEVEL = 7

        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): CropBlock {
            return CropBlock(identifier, registries, data)
        }
    }
}
