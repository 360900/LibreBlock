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

package org.libreblock.gui.rendering.particle

import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import kotlin.math.max

/** The weather particle point of spec `rendering/particles` rule 1, used by the rain splash pass of `rendering/sky` rule 53. */
object ParticleWeather {
    private val RAIN = minecraft("rain")
    private val SMOKE = minecraft("smoke")
    private val MAGMA = minecraft("magma_block")
    private val CAMPFIRES = minecraft("campfires")

    /** Inserts the weather particle of the eligible column at [x], [z] whose heightmap top is [top], at the point draws [a] and [b]. */
    fun point(session: PlaySession, renderer: AbstractParticleRenderer, x: Int, top: Int, z: Int, a: Double, b: Double) {
        val block = BlockPosition(x, top - 1, z)
        val state = ParticleWorld.state(session, block)
        val fluid = ParticleWorld.fluid(state)
        val h = height(state, block, a, b)
        val smoke = fluid.kind == org.libreblock.data.registries.blocks.flags.FluidKind.LAVA || state?.block?.identifier == MAGMA || (state != null && campfire(session, state) && state.properties[BlockProperties.LIT] == true)
        renderer.insert(session, if (smoke) SMOKE else RAIN, x + a, block.y + h, z + b)
    }

    fun seed(time: Long) = time * 312987231L

    fun count(radius: Int, rain: Float, setting: ParticleStatuses): Int {
        val diameter = radius * 2 + 1
        val count = (0.225f * diameter * diameter * rain * rain).toInt()
        return if (setting == ParticleStatuses.DECREASED) count / 2 else count
    }

    /** The point height above the block: the shape top looked up with b as the x fraction and a as the z fraction, or the fluid height. */
    fun height(state: org.libreblock.data.registries.blocks.state.BlockState?, position: BlockPosition, a: Double, b: Double) =
        max(ParticleWorld.shapeTop(state, position, b, a), ParticleWorld.height(ParticleWorld.fluid(state)).toDouble())

    private fun campfire(session: PlaySession, state: org.libreblock.data.registries.blocks.state.BlockState): Boolean {
        val tags = session.tags[MinecraftTagTypes.BLOCK] ?: return false
        return state.block in (tags[CAMPFIRES] ?: return false)
    }
}
