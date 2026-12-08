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

package org.libreblock.data.registries.blocks.types.pixlyzer.wall

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.random.RandomUtil.chance
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.properties.BlockProperties.isPowered
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.properties.InteractBlockHandler
import org.libreblock.data.registries.blocks.types.properties.rendering.RandomDisplayTickable
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.render.texture.simple.dust.DustParticle
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

open class LeverBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : WallMountedBlock(identifier, registries, data), InteractBlockHandler, RandomDisplayTickable {
    private val dustParticleType = registries.particleType[DustParticle]

    private fun spawnParticles(session: PlaySession, blockState: BlockState, blockPosition: BlockPosition, scale: Float) {
        val particle = session.world.particle ?: return
        if (dustParticleType == null) return
        val direction = blockState.getFacing().inverted
        val mountDirection = getRealFacing(blockState)

        val position = (Vec3d(blockPosition) + 0.5).plus((direction.vectord * 0.1) + (mountDirection.vectord * 0.2))

        particle += DustParticle(session, position, MVec3d.EMPTY, DustParticleData(Colors.TRUE_RED.rgba(), scale, dustParticleType))
    }

    override fun randomDisplayTick(session: PlaySession, state: BlockState, position: BlockPosition, random: Random) {
        if (!state.isPowered()) {
            return
        }
        if (random.chance(25)) {
            spawnParticles(session, state, position, 0.5f)
        }
    }

    override fun interact(session: PlaySession, target: BlockTarget, hand: Hands, stack: ItemStack?): InteractionResults {
        val nextState = target.state.cycle(BlockProperties.POWERED)
        session.world[target.blockPosition] = nextState
        spawnParticles(session, nextState, target.blockPosition, 1.0f)

        return InteractionResults.SUCCESS
    }

    companion object : PixLyzerBlockFactory<LeverBlock> {
        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): LeverBlock {
            return LeverBlock(identifier, registries, data)
        }
    }
}
