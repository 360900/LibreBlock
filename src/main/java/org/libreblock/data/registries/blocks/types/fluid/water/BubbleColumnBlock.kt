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

package org.libreblock.data.registries.blocks.types.fluid.water

import de.bixilon.kutil.exception.Broken
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidFilled
import org.libreblock.data.registries.blocks.types.properties.LightedBlock
import org.libreblock.data.registries.blocks.types.properties.rendering.RandomDisplayTickable
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

class BubbleColumnBlock(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : Block(identifier, settings), EntityCollisionHandler, FluidFilled, LightedBlock, RandomDisplayTickable {
    override val hardness: Float get() = Broken("Fluid!")
    override val fluid: WaterFluid = this::fluid.inject(WaterFluid)

    override val lightProperties get() = FluidBlock.LIGHT_PROPERTIES


    override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        if (entity is LocalPlayerEntity && entity.abilities.flying) return
        val up = entity.session.world[position + Directions.UP]
        val drag = state.hasDrag()
        if (up == null || BlockStateFlags.FLUID !in up.flags && entity.session.world.isSpaceEmpty(null, AABB.BLOCK + (position + Directions.UP))) {
            surfaceCollision(physics, drag)
        } else {
            onCollision(physics, drag)
        }
    }

    private fun onCollision(physics: EntityPhysics<*>, drag: Boolean) {
        val velocity = physics.velocity
        physics.velocity.y = if (drag) maxOf(-0.3, velocity.y - 0.03) else minOf(0.7, velocity.y + 0.06)
        physics.fallDistance = 0.0f
    }

    private fun surfaceCollision(physics: EntityPhysics<*>, drag: Boolean) {
        val velocity = physics.velocity
        physics.velocity.y = if (drag) maxOf(-0.9, velocity.y - 0.03) else minOf(1.8, velocity.y + 0.1)
    }


    override fun randomDisplayTick(session: PlaySession, state: BlockState, position: BlockPosition, random: Random) {
        fluid.randomTick(session, state, position, random)
    }

    companion object : BlockFactory<BubbleColumnBlock> {
        override val identifier = minecraft("bubble_column")

        override fun build(registries: Registries, settings: BlockSettings) = BubbleColumnBlock(settings = settings)


        private fun BlockState.hasDrag(): Boolean {
            return this[BlockProperties.BUBBLE_COLUMN_DRAG]
        }
    }
}
