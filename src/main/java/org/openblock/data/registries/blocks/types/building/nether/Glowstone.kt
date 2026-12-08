/*
 * OpenBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.data.registries.blocks.types.building.nether

import org.openblock.data.registries.blocks.factory.BlockFactory
import org.openblock.data.registries.blocks.settings.BlockSettings
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.openblock.data.registries.blocks.types.Block
import org.openblock.data.registries.blocks.types.properties.FullBlock
import org.openblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.item.items.Item
import org.openblock.data.registries.item.items.tool.pickaxe.PickaxeRequirement
import org.openblock.data.registries.item.items.tool.properties.requirement.HandBreakable
import org.openblock.data.registries.registries.Registries
import org.openblock.data.world.chunk.light.types.LightLevel
import org.openblock.protocol.versions.Version

open class Glowstone(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : Block(identifier, settings), HandBreakable, PickaxeRequirement, FullBlock, BlockWithItem<Item> {
    override val item: Item = this::item.inject(identifier)
    override val hardness get() = 0.3f

    override fun buildState(version: Version, settings: BlockStateBuilder): BlockState {
        return settings.build(this, luminance = LightLevel.MAX_LEVEL)
    }

    companion object : BlockFactory<Glowstone> {
        override val identifier = minecraft("glowstone")

        override fun build(registries: Registries, settings: BlockSettings) = Glowstone(settings = settings)
    }
}
