/*
 * LibreBlock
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

package org.libreblock.data.registries.blocks.types.building.plants

import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.legacy.FlatteningRenamedModel
import org.libreblock.data.registries.blocks.types.properties.ReplaceableBlock
import org.libreblock.data.registries.blocks.types.properties.hardness.InstantBreakableBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.offset.RandomOffsetBlock
import org.libreblock.data.registries.blocks.types.properties.offset.RandomOffsetTypes
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.tool.properties.requirement.HandBreakable
import org.libreblock.data.registries.item.items.tool.shears.ShearsRequirement
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.tints.grass.GrassTinted
import org.libreblock.protocol.network.session.play.PlaySession

abstract class FernBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), HandBreakable, ShearsRequirement, BlockWithItem<Item>, OutlinedBlock, RandomOffsetBlock, InstantBreakableBlock, ReplaceableBlock {
    override val randomOffset get() = RandomOffsetTypes.XYZ
    override val item: Item = this::item.inject(identifier)

    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT

    override fun getOutlineShape(session: PlaySession, position: BlockPosition, state: BlockState) = SHAPE

    companion object {
        private val SHAPE = AABB(0.125, 0.0, 0.125, 0.875, 0.8125, 0.875)
    }

    open class DeadBush(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : FernBlock(identifier, settings) {

        companion object : BlockFactory<DeadBush> {
            override val identifier = minecraft("dead_bush")

            override fun build(registries: Registries, settings: BlockSettings) = DeadBush(settings = settings)
        }
    }

    open class Grass(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : FernBlock(identifier, settings), FlatteningRenamedModel, GrassTinted {
        override val legacyModelName get() = minecraft("tall_grass")
        override val tintProvider: TintProvider? = null

        companion object : BlockFactory<Grass> {
            override val identifier = minecraft("grass")

            override fun build(registries: Registries, settings: BlockSettings) = Grass(settings = settings)
        }
    }

    open class ShortGrass(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : Grass(identifier, settings) {

        companion object : BlockFactory<ShortGrass> {
            override val identifier = minecraft("short_grass")

            override fun build(registries: Registries, settings: BlockSettings) = ShortGrass(settings = settings)
        }
    }

    open class Fern(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : FernBlock(identifier, settings), GrassTinted {
        override val tintProvider: TintProvider? = null

        companion object : BlockFactory<Fern> {
            override val identifier = minecraft("fern")

            override fun build(registries: Registries, settings: BlockSettings) = Fern(settings = settings)
        }
    }
}
