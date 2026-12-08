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

package org.libreblock.data.registries.blocks.types.building

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.DirectionUtil.rotateY
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.light.TransparentProperty
import org.libreblock.data.registries.blocks.properties.*
import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.properties.primitives.BooleanProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.InteractBlockHandler
import org.libreblock.data.registries.blocks.types.properties.LightedBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.blocks.types.properties.size.DoubleSizeBlock
import org.libreblock.data.registries.blocks.types.properties.size.DoubleSizeBlock.Companion.HALF
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.tool.axe.AxeRequirement
import org.libreblock.data.registries.item.items.tool.pickaxe.PickaxeRequirement
import org.libreblock.data.registries.item.items.tool.properties.requirement.HandBreakable
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.update.block.ProposedBlockChange
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.versions.Version

abstract class DoorBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), BlockWithItem<Item>, ModelChooser, DoubleSizeBlock, InteractBlockHandler, OutlinedBlock, CollidableBlock, LightedBlock {
    override val item: Item = this::item.inject(identifier)

    override val lightProperties get() = TransparentProperty

    override fun registerProperties(version: Version, list: MapPropertyList) {
        super<Block>.registerProperties(version, list)
        list += HALF; list += HINGE; list += POWERED; list += FACING; list += OPEN
    }

    override fun buildState(version: Version, settings: BlockStateBuilder): BlockState {
        val hinge = settings.properties[HINGE].unsafeCast<Sides>()
        val open = settings.properties[OPEN].toBoolean()
        val facing = settings.properties[FACING].unsafeCast<Directions>()

        val shape = getShape(hinge, open, facing)

        return settings.build(this, collisionShape = shape, outlineShape = shape)
    }

    fun cycleOpen(session: PlaySession, position: BlockPosition, state: BlockState) {
        // TODO: move that to DoubleSizeBlock?

        val chunk = session.world.chunks[position.chunkPosition] ?: return

        val inChunk = position.inChunkPosition
        val top = isTop(state, session)

        val otherPosition = inChunk + if (top) Directions.DOWN else Directions.UP
        val otherState = chunk[otherPosition] ?: return
        if (otherState.block !is DoorBlock) return

        val nextOpen = !state[OPEN]

        chunk.apply(
            ProposedBlockChange(inChunk, state.withProperties(OPEN to nextOpen)),
            ProposedBlockChange(otherPosition, otherState.withProperties(OPEN to nextOpen)),
        )
    }

    private fun getShape(hinge: Sides, open: Boolean, facing: Directions): AABB {
        val direction = when {
            !open -> facing.inverted
            hinge == Sides.LEFT -> facing.rotateY(-1)
            hinge == Sides.RIGHT -> facing.rotateY(1)
            else -> Broken("Hinge: $hinge, open: $open, facing: $facing")
        }
        return SHAPES[direction.ordinal - Directions.SIDE_OFFSET]
    }

    companion object {
        val HINGE = EnumProperty("hinge", Sides.Companion)
        val POWERED = BlockProperties.POWERED
        val FACING = BlockProperties.FACING_HORIZONTAL
        val OPEN = BooleanProperty("open")

        private val SHAPES = arrayOf(
            AABB(0.0, 0.0, 0.0, 1.0, 1.0, 0.1875),
            AABB(0.0, 0.0, 0.8125, 1.0, 1.0, 1.0),
            AABB(0.0, 0.0, 0.0, 0.1875, 1.0, 1.0),
            AABB(0.8125, 0.0, 0.0, 1.0, 1.0, 1.0),
        )
    }

    abstract class WoodenDoor(identifier: ResourceLocation, settings: BlockSettings) : DoorBlock(identifier, settings), HandBreakable, AxeRequirement {
        override val hardness get() = 3.0f

        override fun interact(session: PlaySession, target: BlockTarget, hand: Hands, stack: ItemStack?): InteractionResults {
            cycleOpen(session, target.blockPosition, target.state)
            return InteractionResults.SUCCESS
        }
    }

    open class IronDoor(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : DoorBlock(identifier, settings), PickaxeRequirement {
        override val hardness get() = 5.0f

        override fun interact(session: PlaySession, target: BlockTarget, hand: Hands, stack: ItemStack?): InteractionResults {
            return InteractionResults.FAILED
        }

        companion object : BlockFactory<IronDoor> {
            override val identifier = Namespaces.minecraft("iron_door")

            override fun build(registries: Registries, settings: BlockSettings) = IronDoor(settings = settings)
        }
    }
}
