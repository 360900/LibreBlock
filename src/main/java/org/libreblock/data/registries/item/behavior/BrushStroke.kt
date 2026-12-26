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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.MVec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.input.interaction.InteractionMath

/** What a brushing player aims at and the dust of a stroke, which every client makes for each player it sees. */
object BrushStroke {
    private val BLOCK_PARTICLE = minecraft("block")

    /** The block [player] brushes when looking along [pitch] and [yaw]. */
    fun target(player: PlayerEntity, pitch: Float, yaw: Float): BlockTarget? {
        val targets = player.session.camera.target
        val range = player.attributes[MinecraftAttributes.BLOCK_INTERACTION_RANGE]
        return targets.defaultRay(player, targets.eye(player), InteractionMath.view(pitch, yaw), range, range) as? BlockTarget
    }

    /** Dust at [target], moved by the look of the previous tick. */
    fun dust(player: PlayerEntity, target: BlockTarget, hand: Hands, oldPitch: Float, oldYaw: Float) {
        val session = player.session
        val state = target.state
        if (state.isAir() || state.block.identifier in LevelEventHandler.NO_TERRAIN || state.block.identifier in LevelEventHandler.INVISIBLE_RENDER) return
        val particles = PerItemPredictions.brushDustParticles(target.position, target.direction, hand, player.mainArm, oldPitch, oldYaw, session.world.random)
        val type = session.registries.particleType[BLOCK_PARTICLE] ?: return
        val data = BlockParticleData(state, type)
        for (particle in particles) LevelEventHandler.insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z), data)
    }
}
