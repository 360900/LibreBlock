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

package org.libreblock.data.registries.blocks.types.light.torch

import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.versions.Version
import java.util.*

abstract class RedstoneTorchBlock(identifier: ResourceLocation, registries: Registries, settings: BlockSettings) : AbstractTorchBlock(identifier, settings) {
    override var item: Item = this::item.inject(Standing.identifier)
        protected set

    override fun registerProperties(version: Version, list: MapPropertyList) {
        super.registerProperties(version, list)
        list += LIT
    }

    override fun buildState(version: Version, settings: BlockStateBuilder): BlockState {
        val luminance = if (settings.properties[LIT] == true) 7 else 0
        return settings.build(this, luminance = luminance)
    }

    companion object {
        val LIT = BlockProperties.LIT
    }

    class Standing(identifier: ResourceLocation = Companion.identifier, registries: Registries, settings: BlockSettings) : RedstoneTorchBlock(identifier, registries, settings), StandingTorch {

        companion object : BlockFactory<Standing> {
            override val identifier = minecraft("redstone_torch")

            override fun build(registries: Registries, settings: BlockSettings) = Standing(registries = registries, settings = settings)
        }
    }

    class Wall(identifier: ResourceLocation = Companion.identifier, registries: Registries, settings: BlockSettings) : RedstoneTorchBlock(identifier, registries, settings), WallTorch {

        override fun registerProperties(version: Version, list: MapPropertyList) {
            super.registerProperties(version, list)
            list += WallTorch.FACING
        }

        companion object : BlockFactory<Wall> {
            override val identifier = minecraft("redstone_wall_torch")

            override fun build(registries: Registries, settings: BlockSettings) = Wall(registries = registries, settings = settings)
        }
    }
}
