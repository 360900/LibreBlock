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
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.update.block.ProposedBlockChange
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.PickedBlockRender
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
        if (!version.flattened) return super<Block>.buildState(version, settings) // they depend on the other block in <1.13

        val hinge = settings.properties[HINGE].unsafeCast<Sides>()
        val open = settings.properties[OPEN].toBoolean()
        val facing = settings.properties[FACING].unsafeCast<Directions>()

        val shape = getShape(hinge, open, facing)

        return settings.build(this, collisionShape = shape, outlineShape = shape)
    }

    private fun legacyCycleOpen(chunk: Chunk, inChunk: InChunkPosition, state: BlockState) {
        val next = state.withProperties(OPEN to !state[OPEN])

        chunk[inChunk] = next
    }

    fun cycleOpen(session: PlaySession, position: BlockPosition, state: BlockState) {
        // TODO: move that to DoubleSizeBlock?

        val chunk = session.world.chunks[position.chunkPosition] ?: return

        val inChunk = position.inChunkPosition
        val top = isTop(state, session)

        val otherPosition = inChunk + if (top) Directions.DOWN else Directions.UP
        val otherState = chunk[otherPosition] ?: return
        if (otherState.block !is DoorBlock) return


        if (!session.version.flattened) {
            legacyCycleOpen(chunk, if (top) otherPosition else inChunk, if (top) otherState else state)
            return
        }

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

    private fun getLegacyShape(session: PlaySession, position: BlockPosition, state: BlockState): Shape? {
        val isTop = isTop(state, session)
        val other = session.world[position + if (isTop) Directions.DOWN else Directions.UP]
        if (other == null || other.block !is DoorBlock) return null
        if (isTop(other, session) == isTop) return null  // impossible


        val top = if (isTop) state else other
        val bottom = if (isTop) other else state


        val hinge = top[HINGE]
        val facing = bottom[FACING]
        val open = bottom[OPEN]

        return getShape(hinge, open, facing)
    }

    override fun getOutlineShape(session: PlaySession, position: BlockPosition, state: BlockState): Shape? {
        if (session.version.flattened) return super.getOutlineShape(session, position, state)

        return getLegacyShape(session, position, state)
    }

    override fun getCollisionShape(session: PlaySession, context: CollisionContext, position: BlockPosition, state: BlockState): Shape? {
        if (session.version.flattened) return super.getCollisionShape(session, context, position, state)

        return getLegacyShape(session, position, state)
    }


    override fun bakeModel(context: RenderContext, model: DirectBlockModel) {
        if (context.session.version.flattened) return super.bakeModel(context, model)

        val models: MutableMap<Map<BlockProperty<*>, Any>, BlockRender?> = hashMapOf()
        for (properties in this.properties.unpack()) {
            val renderer = model.choose(properties)?.bake() ?: continue
            models[properties] = renderer
        }
        if (models.isEmpty()) return

        this.model = DoorModel(models)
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

    private class DoorModel(
        val models: Map<Map<BlockProperty<*>, Any>, BlockRender?>
    ) : PickedBlockRender {
        override val default: BlockRender?
            get() = null

        fun pick(half: Halves, hinge: Sides, powered: Boolean, facing: Directions, open: Boolean): BlockRender? {
            return models[mapOf(HALF to half, HINGE to hinge, POWERED to powered, FACING to facing, OPEN to open)]
        }

        override fun pick(state: BlockState, neighbours: Array<BlockState?>): BlockRender? {
            val half = state[HALF]

            val other = if (half == Halves.UPPER) neighbours[Directions.O_DOWN] else neighbours[Directions.O_UP]
            if (other == null || other.block !is DoorBlock) return null
            if (other[HALF] == half) return null // double door is invalid

            val top = if (half == Halves.UPPER) state else other
            val bottom = if (half == Halves.UPPER) other else state

            val hinge = top[HINGE]
            val powered = top[POWERED]
            val facing = bottom[FACING]
            val open = bottom[OPEN]

            return pick(half, hinge, powered, facing, open)
        }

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
